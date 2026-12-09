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
}
