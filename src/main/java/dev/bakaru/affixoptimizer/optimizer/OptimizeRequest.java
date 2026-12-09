package dev.bakaru.affixoptimizer.optimizer;

import dev.bakaru.affixoptimizer.pob.PobBuild;

/**
 * @param build         the build
 * @param slot          PoB slot to optimise ("Ring 1")
 * @param baseType      base type of the new item ("Gold Ring")
 * @param itemLevel     item level of the new item; limits the tiers that can roll
 * @param weights       build score weights
 * @param rules         hard rules
 * @param shortlistSize how many prefixes and how many suffixes go on to the combination steps
 */
public record OptimizeRequest(PobBuild build, String slot, String baseType, int itemLevel, ScoreWeights weights,
                              HardRules rules, int shortlistSize) {

    public static final int DEFAULT_SHORTLIST = 10;

    public OptimizeRequest {
        if (itemLevel < 1 || itemLevel > 100) {
            throw new IllegalArgumentException("item level must be between 1 and 100");
        }
        weights = weights == null ? ScoreWeights.BALANCED : weights;
        rules = rules == null ? HardRules.DEFAULT : rules;
        shortlistSize = shortlistSize <= 0 ? DEFAULT_SHORTLIST : shortlistSize;
    }
}
