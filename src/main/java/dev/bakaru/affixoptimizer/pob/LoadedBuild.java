package dev.bakaru.affixoptimizer.pob;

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
 */
public record LoadedBuild(String className, String ascendancy, Integer level, String mainSkill, BuildStats stats,
                          Map<String, String> items) {

    public LoadedBuild {
        items = items == null ? Map.of() : Map.copyOf(items);
    }
}
