package dev.bakaru.affixoptimizer.advisor;

import java.util.List;
import java.util.Map;

/**
 * One change to the build, measured by PoB.
 *
 * @param kind        what kind of change
 * @param title       what to do, in a few words
 * @param cost        what it costs
 * @param score       build score change (weighted % changes; 0.05 = +5%)
 * @param efficiency  what the ranking uses: score per passive point for tree nodes, the score itself otherwise
 * @param changes     % change of the main numbers (DPS, effective HP, life, energy shield...), keyed by stat
 * @param why         why it helps: the node or gem text and what PoB says it changes
 * @param utility     changes the score does not weigh but you feel in game (cast speed, area, mana cost...)
 * @param warnings    what it breaks or what PoB may not see
 * @param recommended false when it breaks a hard rule or loses more defence than allowed
 */
public record Upgrade(Kind kind, String title, Cost cost, double score, double efficiency,
                      Map<String, Double> changes, List<String> why, List<String> utility, List<String> warnings,
                      boolean recommended) {

    public enum Kind {
        /** take a passive node (and the path to it) */
        PASSIVE,
        /** refund a passive node and take another one */
        RESPEC,
        /** swap a support gem for another */
        SUPPORT
    }

    /**
     * @param passivePoints passive points it takes
     * @param refunds       passive points it refunds (respec)
     * @param currency      trade cost; "0" when it is free, null when unknown (a price check comes later)
     */
    public record Cost(int passivePoints, int refunds, String currency) {

        public static Cost points(int points) {
            return new Cost(points, 0, "0");
        }
    }
}
