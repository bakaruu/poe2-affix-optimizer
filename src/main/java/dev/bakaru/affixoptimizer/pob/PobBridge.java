package dev.bakaru.affixoptimizer.pob;

/**
 * The calculation engine: everything the app knows about damage and defence comes from here.
 * Implementations must be safe to call from many threads at once.
 */
public interface PobBridge {

    /** Loads the build and returns its stats with its own gear. */
    LoadedBuild load(PobBuild build);

    /**
     * Stats of the build with {@code itemText} in {@code slot} instead of the current item.
     *
     * @param slot     PoB slot name, like "Ring 1" or "Body Armour"
     * @param itemText item in PoB text format, or {@code null} for an empty slot
     */
    BuildStats evaluate(PobBuild build, String slot, String itemText);

    /**
     * Passive tree what-ifs: every node reachable within {@code maxDistance} points (small nodes only when they are
     * one point away; further ones count as part of a bigger node's path) and every allocated node that can be
     * taken out alone.
     */
    PassiveReport passives(PobBuild build, int maxDistance);

    /**
     * Support gem what-ifs for one skill group: what each support is worth and every compatible support in its
     * place.
     *
     * @param group PoB's 1-based skill group number, or {@code null} for the main skill
     */
    SupportReport supports(PobBuild build, Integer group);
}
