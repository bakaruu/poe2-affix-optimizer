package dev.bakaru.affixoptimizer.item;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ItemTest {

    static Affix prefix(String group, String line) {
        return new Affix(group + "1", group, AffixType.PREFIX, 1, 1, List.of(line), List.of());
    }

    static Affix suffix(String group, String line) {
        return new Affix(group + "1", group, AffixType.SUFFIX, 1, 1, List.of(line), List.of());
    }

    @Test
    void allowsThreePrefixesAndThreeSuffixes() {
        Item item = Item.empty("Gold Ring", 82)
                .with(prefix("Life", "+119 to maximum Life"))
                .with(prefix("Mana", "+179 to maximum Mana"))
                .with(prefix("FireDamage", "Adds 29 to 45 Fire damage to Attacks"))
                .with(suffix("FireResistance", "+45% to Fire Resistance"))
                .with(suffix("ColdResistance", "+45% to Cold Resistance"))
                .with(suffix("Strength", "+33 to Strength"));

        assertThat(item.prefixes()).hasSize(3);
        assertThat(item.suffixes()).hasSize(3);
        assertThat(item.canAdd(prefix("Evasion", "+233 to Evasion Rating"))).isFalse();
        assertThat(item.canAdd(suffix("Dexterity", "+33 to Dexterity"))).isFalse();
    }

    @Test
    void allowsOneModPerGroup() {
        Item item = Item.empty("Gold Ring", 82).with(prefix("Life", "+119 to maximum Life"));
        Affix lowerLife = new Affix("Life2", "Life", AffixType.PREFIX, 2, 1, List.of("+90 to maximum Life"), List.of());

        assertThat(item.canAdd(lowerLife)).isFalse();
        assertThatThrownBy(() -> item.with(lowerLife)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void writesPobItemText() {
        Item item = Item.empty("Gold Ring", 82)
                .with(prefix("Life", "+119 to maximum Life"))
                .with(suffix("FireResistance", "+45% to Fire Resistance"));

        assertThat(item.toPobText()).isEqualTo("""
                Rarity: Rare
                Optimizer Candidate
                Gold Ring
                Item Level: 82
                +119 to maximum Life
                +45% to Fire Resistance""");
    }

    @Test
    void replaceSwapsOneMod() {
        Affix life = prefix("Life", "+119 to maximum Life");
        Affix mana = prefix("Mana", "+179 to maximum Mana");
        Item item = Item.empty("Gold Ring", 82).with(life).replace(life, mana);
        assertThat(item.affixes()).containsExactly(mana);
    }
}
