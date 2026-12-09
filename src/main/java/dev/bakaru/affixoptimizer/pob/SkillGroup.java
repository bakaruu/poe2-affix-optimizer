package dev.bakaru.affixoptimizer.pob;

import java.util.List;

/**
 * One skill group of the build (PoB's "socket group"): an active skill and its supports.
 *
 * @param index       PoB's 1-based group number; pass it as the main skill to calculate DPS for this group
 * @param label       the group's label in PoB, if any
 * @param slot        item slot the group comes from, if any
 * @param enabled     whether the group is enabled
 * @param main        whether PoB calculates DPS for this group now
 * @param activeSkill the active skill PoB uses for the group
 * @param gems        the gems in the group
 */
public record SkillGroup(int index, String label, String slot, boolean enabled, boolean main, String activeSkill,
                         List<Gem> gems) {

    public SkillGroup {
        gems = gems == null ? List.of() : List.copyOf(gems);
    }

    public record Gem(String name, Integer level, Integer quality, boolean enabled, boolean support) {
    }
}
