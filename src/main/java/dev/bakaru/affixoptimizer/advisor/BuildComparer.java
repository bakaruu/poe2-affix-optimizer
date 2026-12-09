package dev.bakaru.affixoptimizer.advisor;

import dev.bakaru.affixoptimizer.pob.BuildStats;
import dev.bakaru.affixoptimizer.pob.LoadedBuild;
import dev.bakaru.affixoptimizer.pob.PobBridge;
import dev.bakaru.affixoptimizer.pob.PobBuild;
import dev.bakaru.affixoptimizer.pob.PobException;
import dev.bakaru.affixoptimizer.pob.PobXml;
import dev.bakaru.affixoptimizer.pob.SkillGroup;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Explains why another build does more damage (or survives more) than yours: it takes each part of their build
 * (configuration, gems, passive tree, gear, level) and puts it in yours, one at a time, and PoB says what each one is
 * worth. Then it adds the parts one after another, so the steps add up to the whole gap. Each item of their gear is
 * also tried alone in your build.
 */
@Service
public class BuildComparer {

    /** A part of the build: the XML sections it lives in, and its name for people. */
    private record Part(String name, List<String> sections, boolean takesMainSkill) {
    }

    private static final List<Part> PARTS = List.of(
            new Part("Configuración de PoB (enemigo, etapas, cargas...)", List.of("Config"), false),
            new Part("Gemas (niveles, calidad y soportes)", List.of("Skills"), true),
            new Part("Árbol de pasivas y ascendancy (sin joyas)", List.of("Tree"), false),
            new Part("Equipo y joyas", List.of("Items", "Tree"), false));

    private final PobBridge pob;

    public BuildComparer(PobBridge pob) {
        this.pob = pob;
    }

    public CompareReport compare(PobBuild mine, PobBuild theirs) {
        LoadedBuild a = pob.load(mine);
        LoadedBuild b = pob.load(theirs);
        List<String> notes = new ArrayList<>();
        if (!Objects.equals(a.mainSkill(), b.mainSkill())) {
            notes.add("Las dos builds calculan habilidades distintas (" + a.mainSkill() + " y " + b.mainSkill()
                    + "): elige la misma con mainSkillGroup.");
        }
        if (!Objects.equals(a.className(), b.className()) || !Objects.equals(a.ascendancy(), b.ascendancy())) {
            notes.add("Clases distintas: el árbol de una no encaja en la otra; ese paso vale poco.");
        }

        BuildStats base = a.stats();
        List<CompareReport.Step> alone = new ArrayList<>();
        for (Part part : PARTS) {
            PobBuild hybrid = transplant(mine, theirs, part);
            alone.add(step(part.name(), base, b.stats(), measure(hybrid, notes, part.name())));
        }
        String theirLevel = PobXml.buildAttribute(theirs.xml(), "level");
        if (theirLevel != null && !theirLevel.equals(PobXml.buildAttribute(mine.xml(), "level"))) {
            PobBuild hybrid = PobBuild.ofXml(PobXml.withBuildAttribute(mine.xml(), "level", theirLevel));
            alone.add(step("Nivel del personaje (" + theirLevel + ")", base, b.stats(),
                    measure(hybrid, notes, "nivel")));
        }

        // one after another, so the steps add up to their build
        List<CompareReport.Step> path = new ArrayList<>();
        PobBuild current = mine;
        BuildStats before = base;
        for (Part part : PARTS) {
            current = transplant(current, theirs, part);
            BuildStats after = measure(current, notes, part.name());
            if (after != null) {
                path.add(stepBetween(part.name(), before, after, base, b.stats()));
                before = after;
            }
        }

        List<CompareReport.ItemSwap> items = itemSwaps(mine, a, b);
        return new CompareReport(side(a), side(b), alone, path, items, gemDifferences(a, b), notes);
    }

    /** Their sections for this part in our XML. Gems also take their main skill choice. */
    private static PobBuild transplant(PobBuild into, PobBuild from, Part part) {
        String xml = into.xml();
        for (String section : part.sections()) {
            String element = PobXml.section(from.xml(), section);
            if (section.equals("Tree") && !part.sections().contains("Items")) {
                // the tree's jewel sockets point at item ids of the other build: leave them empty
                element = element == null ? null : emptySockets(element);
            }
            xml = PobXml.withSection(xml, section, element);
        }
        if (part.takesMainSkill()) {
            String group = PobXml.buildAttribute(from.xml(), "mainSocketGroup");
            if (group != null) {
                xml = PobXml.withBuildAttribute(xml, "mainSocketGroup", group);
            }
        }
        return PobBuild.ofXml(xml);
    }

    private static final Pattern SOCKETS = Pattern.compile("<Sockets>.*?</Sockets>", Pattern.DOTALL);

    private static String emptySockets(String tree) {
        return SOCKETS.matcher(tree).replaceAll(Matcher.quoteReplacement("<Sockets/>"));
    }

    private BuildStats measure(PobBuild build, List<String> notes, String what) {
        try {
            return pob.load(build).stats();
        } catch (PobException e) {
            notes.add("PoB no pudo calcular «" + what + "»: " + e.getMessage());
            return null;
        }
    }

    /** Each item of theirs, alone, in the same slot of your build. */
    private List<CompareReport.ItemSwap> itemSwaps(PobBuild mine, LoadedBuild a, LoadedBuild b) {
        List<CompareReport.ItemSwap> out = new ArrayList<>();
        for (Map.Entry<String, String> e : b.items().entrySet()) {
            String slot = e.getKey();
            if (slot.contains("Swap") || slot.startsWith("Flask") || slot.contains("Abyssal")) {
                continue;
            }
            if (e.getValue().equals(a.items().get(slot))) {
                continue;
            }
            try {
                BuildStats with = pob.evaluate(mine, slot, e.getValue());
                out.add(new CompareReport.ItemSwap(slot, firstLines(a.items().get(slot)), firstLines(e.getValue()),
                        BuildAdvisor.mainChanges(a.stats(), with)));
            } catch (PobException ex) {
                // a slot your build does not have (jewel sockets of their tree...)
            }
        }
        out.sort(Comparator.comparingDouble((CompareReport.ItemSwap s) -> s.changes().getOrDefault(BuildStats.DPS, 0.0))
                .reversed());
        return out;
    }

    private static String firstLines(String item) {
        if (item == null) {
            return null;
        }
        // "Rarity: Rare / Name / Base": enough to recognise it
        String[] lines = item.split("\n");
        List<String> keep = new ArrayList<>();
        for (String line : lines) {
            String l = line.strip();
            if (l.isEmpty() || l.startsWith("Rarity:") || l.startsWith("Unique ID") || l.startsWith("Item Level")) {
                continue;
            }
            keep.add(l);
            if (keep.size() == 2) {
                break;
            }
        }
        return String.join(", ", keep);
    }

    private static List<String> gemDifferences(LoadedBuild a, LoadedBuild b) {
        SkillGroup mainA = a.skills().stream().filter(SkillGroup::main).findFirst().orElse(null);
        SkillGroup mainB = b.skills().stream().filter(SkillGroup::main).findFirst().orElse(null);
        List<String> out = new ArrayList<>();
        if (mainA == null || mainB == null) {
            return out;
        }
        Map<String, SkillGroup.Gem> gemsA = byName(mainA);
        Map<String, SkillGroup.Gem> gemsB = byName(mainB);
        gemsB.forEach((name, gem) -> {
            SkillGroup.Gem mine = gemsA.get(name);
            if (mine == null) {
                out.add("Ellos usan «" + name + "»" + level(gem) + " y tú no.");
            } else if (!Objects.equals(mine.level(), gem.level()) || !Objects.equals(mine.quality(), gem.quality())) {
                out.add("«" + name + "»: tú" + level(mine) + ", ellos" + level(gem) + ".");
            }
        });
        gemsA.forEach((name, gem) -> {
            if (!gemsB.containsKey(name)) {
                out.add("Tú usas «" + name + "»" + level(gem) + " y ellos no.");
            }
        });
        return out;
    }

    private static Map<String, SkillGroup.Gem> byName(SkillGroup group) {
        Map<String, SkillGroup.Gem> out = new LinkedHashMap<>();
        group.gems().forEach(g -> out.put(g.name(), g));
        return out;
    }

    private static String level(SkillGroup.Gem gem) {
        String q = gem.quality() != null && gem.quality() > 0 ? ", calidad " + gem.quality() : "";
        return " (nivel " + gem.level() + q + ")";
    }

    private static CompareReport.Side side(LoadedBuild b) {
        Map<String, Double> numbers = new LinkedHashMap<>();
        for (String key : new String[]{BuildStats.DPS, "TotalDPS", "TotalDotDPS", "IgniteDPS", BuildStats.TOTAL_EHP,
                BuildStats.LIFE, BuildStats.ENERGY_SHIELD, BuildStats.ARMOUR, BuildStats.EVASION, "CastRate"}) {
            if (b.stats().has(key)) {
                numbers.put(key, Math.round(b.stats().get(key) * 100) / 100.0);
            }
        }
        return new CompareReport.Side(b.className(), b.ascendancy(), b.level(), b.mainSkill(), numbers);
    }

    /** Your build with one part of theirs. */
    private static CompareReport.Step step(String what, BuildStats mine, BuildStats theirs, BuildStats with) {
        if (with == null) {
            return new CompareReport.Step(what, Map.of(), 0, 0);
        }
        return stepBetween(what, mine, with, mine, theirs);
    }

    /** From {@code before} to {@code after}; the share is of the whole DPS gap between the two builds. */
    private static CompareReport.Step stepBetween(String what, BuildStats before, BuildStats after, BuildStats mine,
                                                  BuildStats theirs) {
        Map<String, Double> changes = BuildAdvisor.mainChanges(before, after);
        double gap = theirs.dps() - mine.dps();
        double dpsShare = Math.abs(gap) < 1e-9 ? 0 : (after.dps() - before.dps()) / gap;
        double ehpGap = theirs.totalEhp() - mine.totalEhp();
        double ehpShare = Math.abs(ehpGap) < 1e-9 ? 0 : (after.totalEhp() - before.totalEhp()) / ehpGap;
        return new CompareReport.Step(what, changes, Math.round(dpsShare * 1000) / 1000.0,
                Math.round(ehpShare * 1000) / 1000.0);
    }
}
