package dev.bakaru.affixoptimizer.item;

import java.util.List;
import java.util.Objects;

/**
 * One rollable modifier at one tier, for example "+# to maximum Life" tier 1.
 *
 * @param id       unique id of this mod tier, like the game's mod id ({@code IncreasedLife7})
 * @param group    mod group: an item can carry only one mod from each group
 * @param type     prefix or suffix
 * @param tier     1 is the best tier
 * @param minLevel lowest item level that can roll this tier
 * @param lines    item text lines PoB understands, at the roll used for scoring (usually the max roll)
 * @param tags     mod tags (life, fire, resistance, attack...), informative
 */
public record Affix(String id, String group, AffixType type, int tier, int minLevel, List<String> lines, List<String> tags) {

    public Affix {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(group, "group");
        Objects.requireNonNull(type, "type");
        lines = List.copyOf(lines);
        tags = tags == null ? List.of() : List.copyOf(tags);
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("affix " + id + " has no text lines");
        }
    }

    public String text() {
        return String.join(" / ", lines);
    }
}
