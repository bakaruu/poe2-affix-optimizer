package dev.bakaru.affixoptimizer.advisor;

import dev.bakaru.affixoptimizer.optimizer.HardRules;
import dev.bakaru.affixoptimizer.optimizer.ScoreWeights;
import dev.bakaru.affixoptimizer.pob.PobBuild;

/**
 * @param build           the build, with the main skill already chosen
 * @param weights         how much damage and each kind of defence count
 * @param rules           resistances, chaos target and attributes that must hold
 * @param maxEhpLoss      the most effective HP a change may cost, as a fraction (0.03 = 3%); defence is a floor,
 *                        not something to trade away for damage
 * @param maxDistance     how many passive points away to look for nodes
 * @param supportGroup    skill group whose supports to check (PoB's 1-based number), or null for the main skill
 * @param limit           how many upgrades to keep in each list
 */
public record AdviceRequest(PobBuild build, ScoreWeights weights, HardRules rules, double maxEhpLoss,
                            int maxDistance, Integer supportGroup, int limit) {

    public static final double DEFAULT_MAX_EHP_LOSS = 0.03;
    public static final int DEFAULT_MAX_DISTANCE = 5;
    public static final int DEFAULT_LIMIT = 15;

    public AdviceRequest {
        weights = weights == null ? ScoreWeights.BALANCED : weights;
        rules = rules == null ? HardRules.DEFAULT : rules;
        if (maxEhpLoss < 0 || maxEhpLoss > 1) {
            throw new IllegalArgumentException("maxEhpLoss is a fraction between 0 and 1");
        }
        maxDistance = maxDistance <= 0 ? DEFAULT_MAX_DISTANCE : Math.min(maxDistance, 10);
        limit = limit <= 0 ? DEFAULT_LIMIT : limit;
    }
}
