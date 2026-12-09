package dev.bakaru.affixoptimizer.pob;

import java.util.List;

/**
 * What PoB calculates for support gem changes in one skill group.
 *
 * @param base        stats with the gems as they are
 * @param group       the skill group (PoB's 1-based number)
 * @param activeSkill the group's active skill
 * @param supports    each support in the group: the build without it, and with each other support in its place
 */
public record SupportReport(BuildStats base, int group, String activeSkill, List<CurrentSupport> supports) {

    public SupportReport {
        supports = supports == null ? List.of() : List.copyOf(supports);
    }

    /**
     * @param index   position of the gem in the group (1-based)
     * @param name    the support now
     * @param without stats with this support turned off: what it is worth
     * @param swaps   every compatible support not used anywhere in the build, in its place
     */
    public record CurrentSupport(int index, String name, BuildStats without, List<SupportOption> swaps) {

        public CurrentSupport {
            swaps = swaps == null ? List.of() : List.copyOf(swaps);
        }
    }

    /**
     * @param name    support gem
     * @param lineage lineage supports are rare drops with a trade price; the rest are cheap
     * @param result  stats with it
     */
    public record SupportOption(String name, boolean lineage, BuildStats result) {
    }
}
