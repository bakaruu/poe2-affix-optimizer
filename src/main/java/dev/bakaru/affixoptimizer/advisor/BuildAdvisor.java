package dev.bakaru.affixoptimizer.advisor;

import dev.bakaru.affixoptimizer.advisor.AdviceReport.SupportValue;
import dev.bakaru.affixoptimizer.advisor.Upgrade.Cost;
import dev.bakaru.affixoptimizer.advisor.Upgrade.Kind;
import dev.bakaru.affixoptimizer.optimizer.HardRules;
import dev.bakaru.affixoptimizer.optimizer.HardRules.RuleCheck;
import dev.bakaru.affixoptimizer.pob.BuildStats;
import dev.bakaru.affixoptimizer.pob.LoadedBuild;
import dev.bakaru.affixoptimizer.pob.PassiveReport;
import dev.bakaru.affixoptimizer.pob.PassiveReport.NodeOption;
import dev.bakaru.affixoptimizer.pob.PobBridge;
import dev.bakaru.affixoptimizer.pob.PobException;
import dev.bakaru.affixoptimizer.pob.SkillGroup;
import dev.bakaru.affixoptimizer.pob.SupportReport;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Looks at the whole build, not one item: passive nodes within reach, nodes worth refunding, and support gems.
 * Every number comes from PoB; this class only scores, filters and explains. Defence is a floor: a change that costs
 * more effective HP than allowed, or breaks a hard rule (resistance cap, attributes), is never recommended, however
 * much damage it adds.
 */
@Service
public class BuildAdvisor {

    /** Score of one missing resistance or attribute point closed: half a percent, so capping resistances wins. */
    static final double RULE_POINT_VALUE = 0.005;
    /** Below this a change is noise. */
    static final double MIN_SCORE = 0.001;

    /** Main numbers shown as % changes, in this order. */
    private static final Map<String, String> MAIN = linked(
            BuildStats.DPS, "Daño (DPS)",
            "IgniteDPS", "Ignite DPS",
            BuildStats.TOTAL_EHP, "Vida efectiva (EHP)",
            BuildStats.LIFE, "Vida",
            BuildStats.ENERGY_SHIELD, "Escudo de energía",
            BuildStats.ARMOUR, "Armadura",
            BuildStats.EVASION, "Evasión");

    /** Stats the score does not weigh but that change how the build plays. */
    private static final Map<String, String> UTILITY = linked(
            "CastRate", "Velocidad de lanzamiento (por s)",
            "Speed", "Usos por segundo",
            "AreaOfEffectMod", "Área de efecto",
            "AreaOfEffectRadiusMetres", "Radio de área (m)",
            "EffectiveMovementSpeedMod", "Velocidad de movimiento",
            "ProjectileCount", "Proyectiles",
            "PierceCount", "Atraviesa",
            "ChainMax", "Encadena",
            "DurationMod", "Duración",
            "IgniteChance", "Probabilidad de ignite",
            "FreezeBuildupAvg", "Acumulación de congelación",
            "ManaCost", "Coste de maná",
            "LifeRegenRecovery", "Regeneración de vida (por s)",
            "ManaRegenRecovery", "Regeneración de maná (por s)",
            "LifeLeechRate", "Robo de vida (por s)");

    /** Shown as points, not %. */
    private static final Map<String, String> FLAT = linked(
            "FireResist", "Resistencia al fuego",
            "ColdResist", "Resistencia al frío",
            "LightningResist", "Resistencia al rayo",
            "ChaosResist", "Resistencia al caos",
            "Str", "Fuerza",
            "Dex", "Destreza",
            "Int", "Inteligencia",
            "Spirit", "Espíritu");

    private final PobBridge pob;

    public BuildAdvisor(PobBridge pob) {
        this.pob = pob;
    }

    public AdviceReport advise(AdviceRequest req) {
        LoadedBuild loaded = pob.load(req.build());
        List<String> notes = new ArrayList<>();
        notes.add("Los números de daño son de «" + nz(loaded.mainSkill()) + "». Si tu habilidad principal es otra, "
                + "elige su grupo con mainSkillGroup (lista en 'skills').");
        notes.add("PoB calcula con la configuración guardada en el build (etapas de Flameblast, cargas, estado del "
                + "enemigo...). Si en PoB está mal configurado, estos números también.");

        // tree and gems are independent: two PoB processes work on them at once
        CompletableFuture<SupportReport> gemsLater = CompletableFuture.supplyAsync(
                () -> pob.supports(req.build(), req.supportGroup()), VIRTUAL);
        PassiveReport tree = pob.passives(req.build(), req.maxDistance());
        BuildStats base = tree.base();
        if (tree.points() != null && tree.points().unspent() > 0) {
            notes.add("Tienes " + tree.points().unspent() + " puntos de pasiva sin gastar (" + tree.points().used()
                    + " de " + tree.points().available() + "): empieza por la lista del árbol.");
        }
        if (tree.add().stream().anyMatch(n -> n.stats().stream().anyMatch(s -> s.contains("any Attribute")))) {
            notes.add("Los nodos «+5 a cualquier atributo» se calculan con el atributo que PoB elige por defecto.");
        }

        List<Upgrade> passives = new ArrayList<>(passiveUpgrades(req, base, tree));
        passives.addAll(respecUpgrades(req, base, tree));
        passives.sort(BY_EFFICIENCY);

        List<Upgrade> supports = List.of();
        List<SupportValue> supportValue = List.of();
        try {
            SupportReport gems = join(gemsLater);
            supports = supportUpgrades(req, gems);
            supportValue = gems.supports().stream()
                    .map(s -> new SupportValue(s.name(), mainChanges(gems.base(), s.without()),
                            measure(req, gems.base(), s.without()).utility))
                    .toList();
        } catch (PobException e) {
            notes.add("No se pudieron revisar las gemas de soporte: " + e.getMessage());
        }

        boolean unspent = tree.points() != null && tree.points().unspent() > 0;
        // with points left there is nothing to refund: take the node instead
        List<Upgrade> all = new ArrayList<>(passives.stream().filter(u -> !(unspent && u.kind() == Kind.RESPEC)).toList());
        all.addAll(supports);
        List<Upgrade> top = distinctChanges(all.stream()
                .filter(u -> u.recommended() && u.score() >= MIN_SCORE)
                .sorted(BY_EFFICIENCY)
                .toList()).stream()
                .limit(req.limit())
                .toList();
        Set<String> inTop = new HashSet<>();
        top.forEach(u -> inTop.add(u.title()));
        List<Upgrade> utility = all.stream()
                .filter(u -> u.recommended() && u.score() > -0.005 && !inTop.contains(u.title()))
                .filter(u -> bestUtilityGain(u) >= 0.05)
                .sorted(Comparator.comparingDouble(BuildAdvisor::bestUtilityGain).reversed())
                .limit(req.limit())
                .toList();

        return new AdviceReport(loaded.className(), loaded.ascendancy(), loaded.level(), loaded.mainSkill(),
                loaded.skills(), tree.points(), currentNumbers(base), top,
                passives.stream().limit(req.limit()).toList(),
                perSupport(supports, 3).stream().limit(req.limit()).toList(), supportValue, utility, notes);
    }

    /**
     * Keeps the best upgrade for each thing it gives up and each thing it takes: "swap A for X" and "swap A for Y"
     * cannot both happen, so only the better one stays (same for respecs). Passive adds always stay.
     */
    static List<Upgrade> distinctChanges(List<Upgrade> sorted) {
        Set<String> given = new HashSet<>();
        Set<String> taken = new HashSet<>();
        List<Upgrade> out = new ArrayList<>();
        for (Upgrade u : sorted) {
            if (u.kind() == Kind.PASSIVE) {
                out.add(u);
                continue;
            }
            String[] names = u.title().split("«|»");
            if (names.length < 4) {
                out.add(u);
                continue;
            }
            if (given.add(u.kind() + names[1]) & taken.add(u.kind() + names[3])) {
                out.add(u);
            }
        }
        return out;
    }

    /** At most {@code n} swaps for each support now in the group, best first. */
    private static List<Upgrade> perSupport(List<Upgrade> sorted, int n) {
        Map<String, Integer> count = new java.util.HashMap<>();
        List<Upgrade> out = new ArrayList<>();
        for (Upgrade u : sorted) {
            String[] names = u.title().split("«|»");
            String key = names.length > 1 ? names[1] : u.title();
            if (count.merge(key, 1, Integer::sum) <= n) {
                out.add(u);
            }
        }
        return out;
    }

    private static final Comparator<Upgrade> BY_EFFICIENCY = Comparator
            .comparing(Upgrade::recommended).reversed()
            .thenComparing(Comparator.comparingDouble(Upgrade::efficiency).reversed());

    // ---- passive tree

    private List<Upgrade> passiveUpgrades(AdviceRequest req, BuildStats base, PassiveReport tree) {
        List<Upgrade> out = new ArrayList<>();
        for (NodeOption node : tree.add()) {
            Measured m = measure(req, base, node.result());
            if (m.score < MIN_SCORE && !m.hasUtilityGain()) {
                continue;
            }
            int points = Math.max(1, node.distance());
            List<String> why = new ArrayList<>();
            node.stats().forEach(s -> why.add(node.name() + ": " + s));
            if (!node.path().isEmpty()) {
                why.add("Camino (" + node.path().size() + " puntos más): " + String.join(" → ", node.path()));
            }
            why.addAll(m.why);
            if (points > 1) {
                why.add(String.format(Locale.ROOT, "Por punto: %+.2f%% de puntuación", 100 * m.score / points));
            }
            String title = "Coge «" + node.name() + "» (" + typeName(node.type()) + ", " + points
                    + (points == 1 ? " punto)" : " puntos)");
            out.add(new Upgrade(Kind.PASSIVE, title, Cost.points(points), m.score, m.score / points, m.changes,
                    why, m.utility, m.warnings, m.recommended));
        }
        return out;
    }

    /** Refund a leaf that gives little and take a one-point node that gives more. Approximate: two measurements. */
    private List<Upgrade> respecUpgrades(AdviceRequest req, BuildStats base, PassiveReport tree) {
        record Option(NodeOption node, Measured m) {
        }
        List<Option> removals = tree.remove().stream()
                .map(n -> new Option(n, measure(req, base, n.result())))
                .filter(o -> o.m.recommended)
                .sorted(Comparator.comparingDouble((Option o) -> o.m.score).reversed())
                .limit(3)
                .toList();
        List<Option> adds = tree.add().stream()
                .filter(n -> n.distance() == 1)
                .map(n -> new Option(n, measure(req, base, n.result())))
                .filter(o -> o.m.recommended && o.m.score >= MIN_SCORE)
                .sorted(Comparator.comparingDouble((Option o) -> o.m.score).reversed())
                .limit(3)
                .toList();
        record Pair(int removed, int added, Upgrade upgrade) {
        }
        List<Pair> pairs = new ArrayList<>();
        for (Option r : removals) {
            for (Option a : adds) {
                double net = r.m.score + a.m.score;
                if (net < MIN_SCORE * 2) {
                    continue;
                }
                List<String> why = new ArrayList<>();
                why.add(String.format(Locale.ROOT, "Quitar «%s» (%s) cuesta %+.2f%% de puntuación", r.node.name(),
                        String.join(", ", r.node.stats()), 100 * r.m.score));
                why.add(String.format(Locale.ROOT, "Poner «%s» (%s) da %+.2f%%", a.node.name(),
                        String.join(", ", a.node.stats()), 100 * a.m.score));
                why.add("Aproximado: suma de los dos cambios medidos por separado.");
                List<String> warnings = new ArrayList<>(a.m.warnings);
                if (Math.abs(r.m.score) < 1e-9 && !r.m.hasAnyChange()) {
                    warnings.add("PoB no ve valor en «" + r.node.name() + "»: mira si da algo que PoB no calcula "
                            + "(condiciones, utilidad) antes de quitarlo.");
                }
                Map<String, Double> changes = new LinkedHashMap<>();
                MAIN.keySet().forEach(k -> {
                    double v = r.m.changes.getOrDefault(k, 0.0) + a.m.changes.getOrDefault(k, 0.0);
                    if (Math.abs(v) >= 0.05) {
                        changes.put(k, round(v));
                    }
                });
                pairs.add(new Pair(r.node.id(), a.node.id(), new Upgrade(Kind.RESPEC,
                        "Cambia «" + r.node.name() + "» por «" + a.node.name() + "»", new Cost(0, 1, "0"), net, net,
                        changes, why, a.m.utility, warnings, true)));
            }
        }
        pairs.sort(Comparator.comparing(Pair::upgrade, BY_EFFICIENCY));
        // one suggestion per node on each side
        Set<Integer> usedRemovals = new HashSet<>();
        Set<Integer> usedAdds = new HashSet<>();
        List<Upgrade> out = new ArrayList<>();
        for (Pair p : pairs) {
            if (!usedRemovals.contains(p.removed()) && !usedAdds.contains(p.added())) {
                usedRemovals.add(p.removed());
                usedAdds.add(p.added());
                out.add(p.upgrade());
            }
        }
        return out;
    }

    // ---- support gems

    private List<Upgrade> supportUpgrades(AdviceRequest req, SupportReport gems) {
        List<Upgrade> out = new ArrayList<>();
        BuildStats base = gems.base();
        for (SupportReport.CurrentSupport current : gems.supports()) {
            Map<String, Double> worth = mainChanges(base, current.without());
            List<String> lostWithout = measure(req, base, current.without()).utility;
            for (SupportReport.SupportOption swap : current.swaps()) {
                Measured m = measure(req, base, swap.result());
                if (m.score < MIN_SCORE && !m.hasUtilityGain()) {
                    continue;
                }
                List<String> why = new ArrayList<>();
                why.add("«" + current.name() + "» ahora aporta " + describe(negate(worth))
                        + " a " + nz(gems.activeSkill()) + ".");
                lostWithout.forEach(line -> why.add("Sin «" + current.name() + "»: " + line));
                why.add("«" + swap.name() + "» en su lugar: " + describe(m.changes) + ".");
                why.addAll(m.why);
                List<String> warnings = new ArrayList<>(m.warnings);
                if (swap.lineage()) {
                    warnings.add("Gema lineage: es rara, tiene precio en trade.");
                }
                out.add(new Upgrade(Kind.SUPPORT,
                        "Cambia «" + current.name() + "» por «" + swap.name() + "» en " + nz(gems.activeSkill()),
                        new Cost(0, 0, swap.lineage() ? null : "0"), m.score, m.score, m.changes, why, m.utility,
                        warnings, m.recommended));
            }
        }
        out.sort(BY_EFFICIENCY);
        return out;
    }

    // ---- measuring one change

    /** Score, rules and explanation of going from {@code base} to {@code next}. */
    Measured measure(AdviceRequest req, BuildStats base, BuildStats next) {
        Measured m = new Measured();
        m.score = req.weights().score(base, next);
        m.changes = mainChanges(base, next);
        HardRules rules = req.rules();
        List<RuleCheck> before = rules.check(base);
        List<RuleCheck> after = rules.check(next);
        double gapBefore = before.stream().mapToDouble(RuleCheck::missing).sum();
        double gapAfter = after.stream().mapToDouble(RuleCheck::missing).sum();
        if (gapAfter < gapBefore - 1e-9) {
            m.score += (gapBefore - gapAfter) * RULE_POINT_VALUE;
            m.why.add(String.format(Locale.ROOT, "Cierra %.0f puntos de lo que falta en resistencias/atributos.",
                    gapBefore - gapAfter));
        }
        for (int i = 0; i < after.size() && i < before.size(); i++) {
            if (after.get(i).missing() > before.get(i).missing() + 1e-9) {
                m.recommended = false;
                m.warnings.add(String.format(Locale.ROOT, "Rompe «%s»: %.0f de %.0f.", after.get(i).rule(),
                        after.get(i).value(), after.get(i).target()));
            }
        }
        double ehpBase = base.totalEhp();
        if (ehpBase > 0 && next.totalEhp() < ehpBase * (1 - req.maxEhpLoss()) - 1e-9) {
            m.recommended = false;
            m.warnings.add(String.format(Locale.ROOT, "Pierde %.1f%% de vida efectiva (máximo permitido %.1f%%).",
                    100 * (1 - next.totalEhp() / ehpBase), 100 * req.maxEhpLoss()));
        }
        UTILITY.forEach((key, label) -> {
            double a = base.get(key);
            double b = next.get(key);
            if (Math.abs(b - a) > 1e-9 && (a != 0 || b != 0)) {
                double rel = a == 0 ? 1 : (b - a) / Math.abs(a);
                if (Math.abs(rel) >= 0.005) {
                    m.utility.add(String.format(Locale.ROOT, "%s: %+.1f%% (%s → %s)", label, 100 * rel, fmt(a), fmt(b)));
                    // lower mana cost is the gain there
                    double gain = key.equals("ManaCost") ? -rel : rel;
                    m.bestUtilityGain = Math.max(m.bestUtilityGain, gain);
                }
            }
        });
        FLAT.forEach((key, label) -> {
            double d = next.get(key) - base.get(key);
            if (Math.abs(d) >= 0.5) {
                m.utility.add(String.format(Locale.ROOT, "%s: %+.0f (%s → %s)", label, d, fmt(base.get(key)),
                        fmt(next.get(key))));
            }
        });
        return m;
    }

    static final class Measured {
        double score;
        Map<String, Double> changes = Map.of();
        final List<String> why = new ArrayList<>();
        final List<String> utility = new ArrayList<>();
        final List<String> warnings = new ArrayList<>();
        boolean recommended = true;
        double bestUtilityGain;

        boolean hasUtilityGain() {
            return bestUtilityGain >= 0.05;
        }

        boolean hasAnyChange() {
            return !changes.isEmpty() || !utility.isEmpty();
        }
    }

    private static double bestUtilityGain(Upgrade u) {
        double best = 0;
        for (String line : u.utility()) {
            // "Label: +12.3% (a → b)"; mana cost counts when it goes down
            int colon = line.indexOf(": ");
            int pct = line.indexOf('%');
            if (colon < 0 || pct < colon) {
                continue;
            }
            try {
                double v = Double.parseDouble(line.substring(colon + 2, pct)) / 100;
                best = Math.max(best, line.startsWith("Coste de maná") ? -v : v);
            } catch (NumberFormatException ignored) {
                // flat lines (resistances, attributes) have no %
            }
        }
        return best;
    }

    // ---- helpers

    private static final Executor VIRTUAL = Executors.newVirtualThreadPerTaskExecutor();

    private static <T> T join(CompletableFuture<T> future) {
        try {
            return future.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException re) {
                throw re;
            }
            throw e;
        }
    }

    /** % change of the main numbers that moved at least 0.05%. */
    static Map<String, Double> mainChanges(BuildStats base, BuildStats next) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (String key : MAIN.keySet()) {
            double a = base.get(key);
            double b = next.get(key);
            if (a > 0) {
                double pct = 100 * (b - a) / a;
                if (Math.abs(pct) >= 0.05) {
                    out.put(key, round(pct));
                }
            }
        }
        return out;
    }

    private static Map<String, Double> currentNumbers(BuildStats base) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (String key : MAIN.keySet()) {
            if (base.has(key)) {
                out.put(key, round(base.get(key)));
            }
        }
        for (String key : new String[]{"CastRate", "FireResist", "ColdResist", "LightningResist", "ChaosResist"}) {
            if (base.has(key)) {
                out.put(key, round(base.get(key)));
            }
        }
        return out;
    }

    private static String describe(Map<String, Double> changes) {
        if (changes.isEmpty()) {
            return "nada que PoB mida";
        }
        List<String> parts = new ArrayList<>();
        changes.forEach((k, v) -> parts.add(String.format(Locale.ROOT, "%s %+.1f%%", MAIN.getOrDefault(k, k), v)));
        return String.join(", ", parts);
    }

    private static Map<String, Double> negate(Map<String, Double> changes) {
        Map<String, Double> out = new LinkedHashMap<>();
        // "without it" is -x%: the gem gives back what removing it takes, as a % of the build without it
        changes.forEach((k, v) -> out.put(k, round(v <= -100 ? v : 100 * (-v / 100) / (1 + v / 100))));
        return out;
    }

    private static String typeName(String type) {
        if (type == null) {
            return "nodo";
        }
        return switch (type) {
            case "Notable" -> "notable";
            case "Keystone" -> "keystone";
            case "Socket" -> "hueco de joya";
            default -> "nodo pequeño";
        };
    }

    private static String fmt(double v) {
        return Math.abs(v) >= 100 ? String.format(Locale.ROOT, "%.0f", v) : String.format(Locale.ROOT, "%.2f", v);
    }

    private static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }

    private static String nz(String s) {
        return s == null ? "?" : s;
    }

    private static Map<String, String> linked(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(kv[i], kv[i + 1]);
        }
        return m;
    }
}
