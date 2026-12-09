package dev.bakaru.affixoptimizer.advisor;

import java.util.List;
import java.util.Map;

/**
 * Why another build is stronger than yours.
 *
 * @param mine     your build's main numbers
 * @param theirs   their build's main numbers
 * @param alone    each part of their build put in yours alone: what that part is worth by itself
 * @param path     the parts added one after another (configuration, gems, tree, gear): the steps add up to the gap
 * @param items    each item of theirs alone in the same slot of your build, best first
 * @param gems     differences in the main skill's gems
 * @param notes    things to check before trusting the numbers
 */
public record CompareReport(Side mine, Side theirs, List<Step> alone, List<Step> path, List<ItemSwap> items,
                            List<String> gems, List<String> notes) {

    public record Side(String className, String ascendancy, Integer level, String mainSkill,
                       Map<String, Double> numbers) {
    }

    /**
     * @param what      the part of their build
     * @param changes   % change of the main numbers (DPS, effective HP...) for this step
     * @param dpsShare  part of the whole DPS gap this step closes (1 = all of it)
     * @param ehpShare  part of the whole effective HP gap this step closes
     */
    public record Step(String what, Map<String, Double> changes, double dpsShare, double ehpShare) {
    }

    /**
     * @param slot    PoB slot
     * @param yours   your item (name and base), or null for an empty slot
     * @param theirs  their item
     * @param changes % change of your main numbers with their item
     */
    public record ItemSwap(String slot, String yours, String theirs, Map<String, Double> changes) {
    }
}
