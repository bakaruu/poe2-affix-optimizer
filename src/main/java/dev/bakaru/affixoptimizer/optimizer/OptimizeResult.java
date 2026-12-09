package dev.bakaru.affixoptimizer.optimizer;

import dev.bakaru.affixoptimizer.item.AffixType;
import dev.bakaru.affixoptimizer.optimizer.HardRules.RuleCheck;

import java.util.List;
import java.util.Map;

/**
 * @param itemText       the ideal item, ready to paste into PoB (Items tab, "Create custom")
 * @param slot           slot it goes in
 * @param mainSkill      skill PoB calculated DPS for
 * @param score          build score of the new item against the current one (0.05 = 5% better)
 * @param baseline       key stats with the current item
 * @param result         key stats with the ideal item
 * @param changes        every stat that changed, new minus current
 * @param mods           the chosen mods and their share of the gain
 * @param rules          hard rules with the ideal item
 * @param rulesBroken    rules the current item meets and the ideal item does not (empty when all is fine)
 * @param pobCalculations how many times PoB calculated the build
 * @param millis          time taken
 */
public record OptimizeResult(String itemText, String slot, String mainSkill, double score,
                             Map<String, Double> baseline, Map<String, Double> result, Map<String, Double> changes,
                             List<ChosenMod> mods, List<RuleCheck> rules, List<String> rulesBroken,
                             int pobCalculations, long millis) {

    /**
     * @param share part of the item's total gain that comes from this mod (leave-one-out, sums to about 1)
     */
    public record ChosenMod(String id, String group, AffixType type, int tier, String text, double scoreAlone,
                            double share) {
    }
}
