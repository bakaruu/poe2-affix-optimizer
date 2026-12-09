package dev.bakaru.affixoptimizer.optimizer;

import dev.bakaru.affixoptimizer.pob.BuildStats;

import java.util.Locale;

/**
 * How much each stat counts in the build score. Each weight multiplies the stat's percentage change against the
 * baseline. Resistances are not weighted: they are hard rules (see {@link HardRules}).
 *
 * @param dps           damage (PoB's Full DPS, or the main skill's DPS)
 * @param ehp           effective HP (PoB's TotalEHP)
 * @param pool          life + energy shield
 * @param armourEvasion armour + evasion
 */
public record ScoreWeights(double dps, double ehp, double pool, double armourEvasion) {

    public static final ScoreWeights GLASS_CANNON = new ScoreWeights(1.0, 0.0, 0.0, 0.0);
    public static final ScoreWeights BALANCED = new ScoreWeights(0.6, 0.25, 0.1, 0.05);
    public static final ScoreWeights TANKY = new ScoreWeights(0.3, 0.45, 0.15, 0.1);

    public ScoreWeights {
        if (dps < 0 || ehp < 0 || pool < 0 || armourEvasion < 0) {
            throw new IllegalArgumentException("weights cannot be negative");
        }
        if (dps + ehp + pool + armourEvasion == 0) {
            throw new IllegalArgumentException("at least one weight must be above zero");
        }
    }

    public static ScoreWeights profile(String name) {
        return switch (name == null ? "balanced" : name.toLowerCase(Locale.ROOT).replace('-', '_')) {
            case "glass_cannon", "glasscannon", "damage" -> GLASS_CANNON;
            case "balanced" -> BALANCED;
            case "tanky", "tank", "defence", "defense" -> TANKY;
            default -> throw new IllegalArgumentException("unknown profile '" + name
                    + "': use glass_cannon, balanced or tanky, or give your own weights");
        };
    }

    /** Weighted sum of percentage changes from {@code base} to {@code next}. 0 means no change, 0.05 is +5%. */
    public double score(BuildStats base, BuildStats next) {
        return dps * change(base.dps(), next.dps())
                + ehp * change(base.totalEhp(), next.totalEhp())
                + pool * change(pool(base), pool(next))
                + armourEvasion * change(armourEvasion(base), armourEvasion(next));
    }

    private static double pool(BuildStats s) {
        return s.get(BuildStats.LIFE) + s.get(BuildStats.ENERGY_SHIELD);
    }

    private static double armourEvasion(BuildStats s) {
        return s.get(BuildStats.ARMOUR) + s.get(BuildStats.EVASION);
    }

    private static double change(double base, double next) {
        // a stat at 0 (no armour, say) counts each point as 1% so going from 0 to something still helps
        double denominator = Math.max(Math.abs(base), 100.0);
        return (next - base) / denominator;
    }
}
