package dev.bakaru.affixoptimizer.optimizer;

import dev.bakaru.affixoptimizer.pob.BuildStats;
import dev.bakaru.affixoptimizer.pob.BuildStats.Element;

import java.util.ArrayList;
import java.util.List;

/**
 * Rules an item must not break: elemental resistances at their cap, chaos resistance at a target, and the
 * attribute requirements of the gear and gems still met.
 *
 * @param chaosResistTarget chaos resistance to reach (0 to ignore unless it goes negative)
 * @param checkAttributes   whether attribute requirements count
 */
public record HardRules(double chaosResistTarget, boolean checkAttributes) {

    public static final HardRules DEFAULT = new HardRules(0, true);

    /**
     * How far the stats are from meeting every rule, in points (resistance % plus missing attribute points).
     * 0 means every rule is met. The optimizer fills this gap first.
     */
    public double gap(BuildStats stats) {
        return check(stats).stream().mapToDouble(RuleCheck::missing).sum();
    }

    public List<RuleCheck> check(BuildStats stats) {
        List<RuleCheck> checks = new ArrayList<>();
        for (Element element : Element.ELEMENTAL) {
            double cap = stats.resistCap(element);
            checks.add(new RuleCheck(element.pobName() + " resistance at cap", stats.resist(element), cap));
        }
        checks.add(new RuleCheck("Chaos resistance target", stats.resist(Element.CHAOS),
                Math.min(chaosResistTarget, stats.resistCap(Element.CHAOS))));
        if (checkAttributes) {
            addAttribute(checks, stats, "Strength", "Str");
            addAttribute(checks, stats, "Dexterity", "Dex");
            addAttribute(checks, stats, "Intelligence", "Int");
        }
        return checks;
    }

    private static void addAttribute(List<RuleCheck> checks, BuildStats stats, String name, String key) {
        if (stats.has("Req" + key)) {
            checks.add(new RuleCheck(name + " requirement", stats.get(key), stats.get("Req" + key)));
        }
    }

    /** One rule: {@code value} must reach {@code target}. */
    public record RuleCheck(String rule, double value, double target) {

        public boolean met() {
            return value >= target - 1e-9;
        }

        public double missing() {
            return Math.max(0, target - value);
        }
    }
}
