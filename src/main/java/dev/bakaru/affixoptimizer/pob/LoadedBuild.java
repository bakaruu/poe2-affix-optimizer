package dev.bakaru.affixoptimizer.pob;

import java.util.List;
import java.util.Map;

/**
 * What PoB reports after loading a build.
 *
 * @param className  character class
 * @param ascendancy ascendancy, or "None"
 * @param level      character level
 * @param mainSkill  name of the main skill PoB calculates DPS for
 * @param stats      stats with the build's own gear
 * @param items      the item text equipped in each slot, keyed by PoB slot name ("Ring 1", "Helmet"...)
 * @param skills     the build's skill groups; the one marked main is the one DPS is for
 * @param points     passive points used and available, if known
 */
public record LoadedBuild(String className, String ascendancy, Integer level, String mainSkill, BuildStats stats,
                          Map<String, String> items, List<SkillGroup> skills, PassivePoints points) {

    public LoadedBuild {
        items = items == null ? Map.of() : Map.copyOf(items);
        skills = skills == null ? List.of() : List.copyOf(skills);
    }

    public LoadedBuild(String className, String ascendancy, Integer level, String mainSkill, BuildStats stats,
                       Map<String, String> items) {
        this(className, ascendancy, level, mainSkill, stats, items, List.of(), null);
    }
}
