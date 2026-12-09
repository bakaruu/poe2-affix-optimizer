package dev.bakaru.affixoptimizer.item;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A rare item made of a base type plus up to {@value #MAX_PREFIXES} prefixes and {@value #MAX_SUFFIXES} suffixes.
 * Immutable: the {@code with...} methods return a new item.
 */
public record Item(String name, String baseType, int itemLevel, List<Affix> affixes) {

    public static final int MAX_PREFIXES = 3;
    public static final int MAX_SUFFIXES = 3;

    public Item {
        Objects.requireNonNull(baseType, "baseType");
        name = name == null || name.isBlank() ? "Optimizer Candidate" : name;
        affixes = List.copyOf(affixes);
        if (count(affixes, AffixType.PREFIX) > MAX_PREFIXES || count(affixes, AffixType.SUFFIX) > MAX_SUFFIXES) {
            throw new IllegalArgumentException("too many prefixes or suffixes: " + affixes);
        }
    }

    public static Item empty(String baseType, int itemLevel) {
        return new Item(null, baseType, itemLevel, List.of());
    }

    public List<Affix> prefixes() {
        return affixes.stream().filter(a -> a.type() == AffixType.PREFIX).toList();
    }

    public List<Affix> suffixes() {
        return affixes.stream().filter(a -> a.type() == AffixType.SUFFIX).toList();
    }

    /** True when the affix fits: a free prefix or suffix slot and no mod of the same group yet. */
    public boolean canAdd(Affix affix) {
        int max = affix.type() == AffixType.PREFIX ? MAX_PREFIXES : MAX_SUFFIXES;
        return count(affixes, affix.type()) < max
                && affixes.stream().noneMatch(a -> a.group().equals(affix.group()));
    }

    public Item with(Affix affix) {
        if (!canAdd(affix)) {
            throw new IllegalArgumentException("cannot add " + affix.id() + " to " + affixes);
        }
        List<Affix> next = new ArrayList<>(affixes);
        next.add(affix);
        return new Item(name, baseType, itemLevel, next);
    }

    public Item without(Affix affix) {
        List<Affix> next = new ArrayList<>(affixes);
        next.remove(affix);
        return new Item(name, baseType, itemLevel, next);
    }

    public Item replace(Affix old, Affix replacement) {
        return without(old).with(replacement);
    }

    /** The item as text in the format PoB pastes (the same as Ctrl+C in game, minus the separators). */
    public String toPobText() {
        StringBuilder sb = new StringBuilder();
        sb.append("Rarity: Rare\n");
        sb.append(name).append('\n');
        sb.append(baseType).append('\n');
        sb.append("Item Level: ").append(itemLevel).append('\n');
        for (Affix affix : affixes) {
            for (String line : affix.lines()) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString().stripTrailing();
    }

    private static long count(List<Affix> affixes, AffixType type) {
        return affixes.stream().filter(a -> a.type() == type).count();
    }
}
