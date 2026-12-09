package dev.bakaru.affixoptimizer.pob;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A stand-in for PoB with a made-up, deterministic stat model, so tests and demos run without Lua.
 * It reads the usual item lines (life, resistances, attributes, damage, attack speed...) and builds stats for an
 * imaginary fire attack build. The numbers mean nothing in game; only the direction of each change does.
 */
public class FakePobBridge implements PobBridge {

    private static final Pattern NUMBER_LINE = Pattern.compile("^\\+?(-?\\d+(?:\\.\\d+)?)%? (?:to )?(.+)$");
    private static final Pattern ADDS = Pattern.compile("^Adds (\\d+) to (\\d+) (\\w+) [Dd]amage(?: to Attacks)?$");

    private final Map<String, Double> base;
    private final Map<String, String> equipped;

    public FakePobBridge() {
        this(defaultBase(), Map.of());
    }

    /**
     * @param base     stats of the build with nothing in the evaluated slots
     * @param equipped item text in each slot, used for {@link #load}
     */
    public FakePobBridge(Map<String, Double> base, Map<String, String> equipped) {
        this.base = Map.copyOf(base);
        this.equipped = Map.copyOf(equipped);
    }

    public static Map<String, Double> defaultBase() {
        Map<String, Double> b = new HashMap<>();
        b.put("Life", 1500.0);
        b.put("EnergyShield", 0.0);
        b.put("Mana", 600.0);
        b.put("Armour", 2000.0);
        b.put("Evasion", 3000.0);
        b.put("FireResist", 40.0);
        b.put("ColdResist", 60.0);
        b.put("LightningResist", 30.0);
        b.put("ChaosResist", 0.0);
        b.put("Str", 80.0);
        b.put("Dex", 120.0);
        b.put("Int", 60.0);
        b.put("ReqStr", 70.0);
        b.put("ReqDex", 110.0);
        b.put("ReqInt", 40.0);
        b.put("BaseDPS", 10000.0);
        return b;
    }

    /** Made-up passive nodes within reach: name, type, distance, stat lines. */
    private static final List<FakeNode> REACHABLE = List.of(
            new FakeNode(1, "Fake Fire Notable", "Notable", 3, List.of("30% increased Fire Damage")),
            new FakeNode(2, "Fake Life Node", "Normal", 1, List.of("+40 to maximum Life")),
            new FakeNode(3, "Fake Speed Node", "Normal", 1, List.of("8% increased Attack Speed")),
            new FakeNode(4, "Fake Resist Node", "Normal", 1, List.of("+15% to Lightning Resistance")),
            new FakeNode(5, "Fake Armour Notable", "Notable", 2, List.of("+400 to Armour")));
    /** Made-up allocated leaves: removing one takes its stats away. */
    private static final List<FakeNode> LEAVES = List.of(
            new FakeNode(11, "Fake Evasion Node", "Normal", 0, List.of("+200 to Evasion Rating")),
            new FakeNode(12, "Fake Fire Res Node", "Normal", 0, List.of("+20% to Fire Resistance")));
    /** Supports in the fake main skill, and the stat line each one stands for. */
    private static final Map<String, String> SUPPORTS = linked(
            "Fake Damage Support", "20% increased Fire Damage",
            "Fake Utility Support", "+5 to Dexterity");
    /** Supports not in use, and their stat line. */
    private static final Map<String, String> SPARE_SUPPORTS = linked(
            "Fake Big Damage Support", "40% increased Fire Damage",
            "Fake Speed Support", "15% increased Attack Speed",
            "Fake Lineage Support", "60% increased Fire Damage");

    private static Map<String, String> linked(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(kv[i], kv[i + 1]);
        }
        return m;
    }

    private record FakeNode(int id, String name, String type, int distance, List<String> stats) {
    }

    @Override
    public LoadedBuild load(PobBuild build) {
        Map<String, Double> raw = withEverything();
        List<SkillGroup.Gem> gems = new ArrayList<>();
        gems.add(new SkillGroup.Gem("Fake Fire Arrow", 20, 0, true, false));
        SUPPORTS.keySet().forEach(name -> gems.add(new SkillGroup.Gem(name, 1, 0, true, true)));
        List<SkillGroup> skills = List.of(
                new SkillGroup(1, "Main", null, true, true, "Fake Fire Arrow", gems),
                new SkillGroup(2, null, null, true, false, "Fake Totem",
                        List.of(new SkillGroup.Gem("Fake Totem", 20, 0, true, false))));
        return new LoadedBuild("Ranger", "Deadeye", 90, "Fake Fire Arrow", finish(raw), equipped, skills,
                new PassivePoints(110, 112));
    }

    /** Base stats plus the gear, the allocated leaves and the supports. */
    private Map<String, Double> withEverything() {
        Map<String, Double> raw = new HashMap<>(base);
        equipped.values().forEach(text -> applyItem(raw, text));
        LEAVES.forEach(n -> n.stats().forEach(line -> applyLine(raw, line)));
        SUPPORTS.values().forEach(line -> applyLine(raw, line));
        return raw;
    }

    @Override
    public PassiveReport passives(PobBuild build, int maxDistance) {
        BuildStats now = finish(withEverything());
        List<PassiveReport.NodeOption> add = new ArrayList<>();
        for (FakeNode n : REACHABLE) {
            if (n.distance() <= maxDistance) {
                Map<String, Double> raw = withEverything();
                n.stats().forEach(line -> applyLine(raw, line));
                List<String> path = n.distance() > 1 ? java.util.Collections.nCopies(n.distance() - 1, "Fake Path Node")
                        : List.of();
                add.add(new PassiveReport.NodeOption(n.id(), n.name(), n.type(), n.stats(), n.distance(), path,
                        finish(raw)));
            }
        }
        List<PassiveReport.NodeOption> remove = new ArrayList<>();
        for (FakeNode n : LEAVES) {
            Map<String, Double> raw = withEverything();
            n.stats().forEach(line -> applyLine(raw, negate(line)));
            remove.add(new PassiveReport.NodeOption(n.id(), n.name(), n.type(), n.stats(), 0, List.of(), finish(raw)));
        }
        return new PassiveReport(now, add, remove, new PassivePoints(110, 112));
    }

    @Override
    public SupportReport supports(PobBuild build, Integer group) {
        BuildStats now = finish(withEverything());
        List<SupportReport.CurrentSupport> current = new ArrayList<>();
        int index = 2;
        for (Map.Entry<String, String> support : SUPPORTS.entrySet()) {
            Map<String, Double> without = withEverything();
            applyLine(without, negate(support.getValue()));
            List<SupportReport.SupportOption> swaps = new ArrayList<>();
            SPARE_SUPPORTS.forEach((name, line) -> {
                Map<String, Double> raw = withEverything();
                applyLine(raw, negate(support.getValue()));
                applyLine(raw, line);
                swaps.add(new SupportReport.SupportOption(name, name.contains("Lineage"), finish(raw)));
            });
            current.add(new SupportReport.CurrentSupport(index++, support.getKey(), finish(without), swaps));
        }
        return new SupportReport(now, group == null ? 1 : group, "Fake Fire Arrow", current);
    }

    /** "+40 to maximum Life" becomes "-40 to maximum Life". */
    private static String negate(String line) {
        String plain = line.startsWith("+") ? line.substring(1) : line;
        return plain.startsWith("-") ? plain.substring(1) : "-" + plain;
    }

    @Override
    public BuildStats evaluate(PobBuild build, String slot, String itemText) {
        Map<String, Double> raw = new HashMap<>(base);
        LEAVES.forEach(n -> n.stats().forEach(line -> applyLine(raw, line)));
        SUPPORTS.values().forEach(line -> applyLine(raw, line));
        equipped.forEach((s, text) -> {
            if (!s.equals(slot)) {
                applyItem(raw, text);
            }
        });
        if (itemText != null) {
            applyItem(raw, itemText);
        }
        return finish(raw);
    }

    private static void applyItem(Map<String, Double> raw, String itemText) {
        for (String line : itemText.split("\n")) {
            applyLine(raw, line.strip());
        }
    }

    private static void applyLine(Map<String, Double> raw, String line) {
        Matcher adds = ADDS.matcher(line);
        if (adds.matches()) {
            double avg = (Double.parseDouble(adds.group(1)) + Double.parseDouble(adds.group(2))) / 2;
            // fire counts fully for a fire attack, physical and other elements partly
            double factor = switch (adds.group(3).toLowerCase()) {
                case "fire" -> 1.0;
                case "physical" -> 0.8;
                default -> 0.5;
            };
            add(raw, "FlatDamage", avg * factor);
            return;
        }
        Matcher m = NUMBER_LINE.matcher(line);
        if (!m.matches()) {
            return;
        }
        double v = Double.parseDouble(m.group(1));
        String rest = m.group(2);
        switch (rest) {
            case "maximum Life" -> add(raw, "Life", v);
            case "maximum Energy Shield" -> add(raw, "EnergyShield", v);
            case "maximum Mana" -> add(raw, "Mana", v);
            case "Armour", "Armour Rating" -> add(raw, "Armour", v);
            case "Evasion Rating" -> add(raw, "Evasion", v);
            case "Fire Resistance" -> add(raw, "FireResist", v);
            case "Cold Resistance" -> add(raw, "ColdResist", v);
            case "Lightning Resistance" -> add(raw, "LightningResist", v);
            case "Chaos Resistance" -> add(raw, "ChaosResist", v);
            case "all Elemental Resistances" -> {
                add(raw, "FireResist", v);
                add(raw, "ColdResist", v);
                add(raw, "LightningResist", v);
            }
            case "Strength" -> add(raw, "Str", v);
            case "Dexterity" -> add(raw, "Dex", v);
            case "Intelligence" -> add(raw, "Int", v);
            case "all Attributes" -> {
                add(raw, "Str", v);
                add(raw, "Dex", v);
                add(raw, "Int", v);
            }
            case "increased Fire Damage", "increased Damage", "increased Elemental Damage",
                 "increased Attack Damage" -> add(raw, "IncDamage", v);
            case "increased Physical Damage" -> add(raw, "IncDamage", v * 0.5);
            case "increased Attack Speed" -> add(raw, "IncSpeed", v);
            case "increased Critical Hit Chance", "increased Critical Hit Chance for Attacks" -> add(raw, "IncCrit", v);
            case "Accuracy Rating" -> add(raw, "IncDamage", v / 100);
            default -> {
                // not modelled
            }
        }
    }

    private static void add(Map<String, Double> raw, String key, double v) {
        raw.merge(key, v, Double::sum);
    }

    private static BuildStats finish(Map<String, Double> raw) {
        Map<String, Double> out = new HashMap<>();
        for (String key : new String[]{"Life", "EnergyShield", "Mana", "Armour", "Evasion", "Str", "Dex", "Int",
                "ReqStr", "ReqDex", "ReqInt"}) {
            out.put(key, raw.getOrDefault(key, 0.0));
        }
        // a little life from strength, like the game
        out.put("Life", out.get("Life") + Math.floor(out.get("Str") / 2));
        for (String element : new String[]{"Fire", "Cold", "Lightning", "Chaos"}) {
            double total = raw.getOrDefault(element + "Resist", 0.0);
            out.put(element + "ResistTotal", total);
            out.put(element + "Resist", Math.min(total, 75.0));
            out.put(element + "ResistMax", 75.0);
            out.put(element + "ResistOverCap", Math.max(0, total - 75.0));
        }
        double dps = raw.getOrDefault("BaseDPS", 0.0)
                * (1 + raw.getOrDefault("IncDamage", 0.0) / 100 + raw.getOrDefault("FlatDamage", 0.0) / 60)
                * (1 + raw.getOrDefault("IncSpeed", 0.0) / 100)
                * (1 + raw.getOrDefault("IncCrit", 0.0) / 400)
                * (1 + (out.get("Dex") - 100) / 1000);
        out.put("CombinedDPS", dps);
        out.put(BuildStats.DPS, dps);
        double pool = out.get("Life") + out.get("EnergyShield");
        double avgEle = (out.get("FireResist") + out.get("ColdResist") + out.get("LightningResist")) / 3;
        double mitigation = (1 + out.get("Armour") / 10000) * (1 + out.get("Evasion") / 20000)
                / (1 - avgEle / 100) / (1 - out.get("ChaosResist") / 400);
        out.put(BuildStats.TOTAL_EHP, pool * mitigation);
        return new BuildStats(out);
    }
}
