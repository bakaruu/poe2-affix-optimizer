package dev.bakaru.affixoptimizer.moddata;

import dev.bakaru.affixoptimizer.item.Affix;
import dev.bakaru.affixoptimizer.item.AffixType;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModDataRepositoryTest {

    private final ModDataRepository repo = new ModDataRepository(JsonMapper.builder().build());

    @Test
    void loadsRingData() {
        ModPool ring = repo.poolForBase("Gold Ring").orElseThrow();
        assertThat(ring.slots()).containsExactly("Ring 1", "Ring 2");
        assertThat(ring.affixes()).isNotEmpty();
        assertThat(ring.affixes()).allSatisfy(a -> assertThat(a.lines()).isNotEmpty());
    }

    @Test
    void topTiersKeepsTheBestTierPerGroup() {
        List<Affix> top = repo.topTiers("Gold Ring", 82);
        assertThat(top).extracting(Affix::group).doesNotHaveDuplicates();
        assertThat(top).extracting(Affix::tier).containsOnly(1);
        assertThat(top).anySatisfy(a -> {
            assertThat(a.group()).isEqualTo("IncreasedLife");
            assertThat(a.type()).isEqualTo(AffixType.PREFIX);
        });
        assertThat(top).anySatisfy(a -> assertThat(a.group()).isEqualTo("FireResistance"));
    }

    @Test
    void lowItemLevelGetsLowerTiers() {
        Affix lifeAt82 = life(repo.topTiers("Gold Ring", 82));
        Affix lifeAt10 = life(repo.topTiers("Gold Ring", 10));
        assertThat(lifeAt10.minLevel()).isLessThanOrEqualTo(10);
        assertThat(lifeAt10.tier()).isGreaterThan(lifeAt82.tier());
    }

    @Test
    void unknownBaseIsAnError() {
        assertThatThrownBy(() -> repo.topTiers("Wooden Spoon", 82)).isInstanceOf(IllegalArgumentException.class);
    }

    private static Affix life(List<Affix> affixes) {
        return affixes.stream().filter(a -> a.group().equals("IncreasedLife")).findFirst().orElseThrow();
    }
}
