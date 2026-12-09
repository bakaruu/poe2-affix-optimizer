package dev.bakaru.affixoptimizer.moddata;

import dev.bakaru.affixoptimizer.item.Affix;

import java.util.List;

/**
 * Every affix that can roll on one item class, loaded from {@code classpath:moddata/*.json}.
 *
 * @param itemClass   item class, for example "Ring"
 * @param slots       PoB slot names the class fits in ("Ring 1", "Ring 2")
 * @param bases       base types of the class ("Gold Ring", "Ruby Ring"...)
 * @param gameVersion game patch the data was taken from
 * @param source      where the numbers come from
 * @param affixes     every tier of every mod
 */
public record ModPool(String itemClass, List<String> slots, List<String> bases, String gameVersion, String source,
                      List<Affix> affixes) {

    public ModPool {
        slots = List.copyOf(slots);
        bases = List.copyOf(bases);
        affixes = List.copyOf(affixes);
    }
}
