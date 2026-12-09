package dev.bakaru.affixoptimizer.optimizer;

import dev.bakaru.affixoptimizer.item.AffixType;
import dev.bakaru.affixoptimizer.moddata.ModDataRepository;
import dev.bakaru.affixoptimizer.pob.BuildStats;
import dev.bakaru.affixoptimizer.pob.FakePobBridge;
import dev.bakaru.affixoptimizer.pob.PobBuild;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AffixOptimizerTest {

    private static final PobBuild BUILD = PobBuild.ofXml("<PathOfBuilding2/>");
    private final ModDataRepository modData = new ModDataRepository(JsonMapper.builder().build());

    private OptimizeResult run(FakePobBridge pob, ScoreWeights weights) {
        return new AffixOptimizer(pob, modData).optimize(
                new OptimizeRequest(BUILD, "Ring 1", "Gold Ring", 82, weights, HardRules.DEFAULT, 10));
    }

    @Test
    void fillsThreePrefixesAndThreeSuffixes() {
        OptimizeResult result = run(new FakePobBridge(), ScoreWeights.BALANCED);

        assertThat(result.mods()).filteredOn(m -> m.type() == AffixType.PREFIX).hasSize(3);
        assertThat(result.mods()).filteredOn(m -> m.type() == AffixType.SUFFIX).hasSize(3);
        assertThat(result.mods()).extracting(OptimizeResult.ChosenMod::group).doesNotHaveDuplicates();
        assertThat(result.itemText()).startsWith("Rarity: Rare\n").contains("Gold Ring");
        assertThat(result.score()).isPositive();
        assertThat(result.pobCalculations()).isPositive();
    }

    @Test
    void closesTheResistanceGapFirst() {
        // fake build: fire 40, cold 60, lightning 30 without the ring; uncapped resistances must be fixed first
        OptimizeResult result = run(new FakePobBridge(), ScoreWeights.GLASS_CANNON);

        assertThat(result.result().get("FireResist")).isEqualTo(75.0);
        assertThat(result.result().get("ColdResist")).isEqualTo(75.0);
        assertThat(result.result().get("LightningResist")).isEqualTo(75.0);
        assertThat(result.mods()).anySatisfy(m -> assertThat(m.group()).containsAnyOf("Resistance", "Resistances"));
    }

    @Test
    void glassCannonTakesDamagePrefixesWhenResistancesAreCapped() {
        Map<String, Double> capped = new HashMap<>(FakePobBridge.defaultBase());
        capped.put("FireResist", 90.0);
        capped.put("ColdResist", 90.0);
        capped.put("LightningResist", 90.0);
        OptimizeResult result = run(new FakePobBridge(capped, Map.of()), ScoreWeights.GLASS_CANNON);

        assertThat(result.rulesBroken()).isEmpty();
        assertThat(result.mods()).filteredOn(m -> m.type() == AffixType.PREFIX)
                .extracting(OptimizeResult.ChosenMod::group)
                .allSatisfy(g -> assertThat(g).containsAnyOf("Damage", "Accuracy"));
        assertThat(result.changes().get("DPS")).isPositive();
    }

    @Test
    void sharesAddUpToAboutOne() {
        OptimizeResult result = run(new FakePobBridge(), ScoreWeights.TANKY);
        double total = result.mods().stream().mapToDouble(OptimizeResult.ChosenMod::share).sum();
        assertThat(total).isBetween(0.99, 1.01);
    }

    @Test
    void beatsTheCurrentItem() {
        String current = """
                Rarity: Rare
                Current Ring
                Gold Ring
                +60 to maximum Life
                +30% to Fire Resistance
                +35% to Lightning Resistance
                +15% to Cold Resistance""";
        FakePobBridge pob = new FakePobBridge(FakePobBridge.defaultBase(), Map.of("Ring 1", current));
        OptimizeResult result = run(pob, ScoreWeights.BALANCED);

        assertThat(result.score()).isPositive();
        assertThat(result.rulesBroken()).isEmpty();
    }

    @Test
    void callsPobFromManyThreadsAtOnce() {
        AtomicInteger inFlight = new AtomicInteger();
        AtomicInteger maxInFlight = new AtomicInteger();
        FakePobBridge slow = new FakePobBridge() {
            @Override
            public BuildStats evaluate(PobBuild build, String slot, String itemText) {
                maxInFlight.accumulateAndGet(inFlight.incrementAndGet(), Math::max);
                try {
                    Thread.sleep(2);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                inFlight.decrementAndGet();
                return super.evaluate(build, slot, itemText);
            }
        };
        run(slow, ScoreWeights.BALANCED);
        assertThat(maxInFlight.get()).isGreaterThan(1);
    }

    @Test
    void rejectsWrongSlotForBase() {
        assertThatThrownBy(() -> new AffixOptimizer(new FakePobBridge(), modData).optimize(
                new OptimizeRequest(BUILD, "Helmet", "Gold Ring", 82, null, null, 0)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Ring 1");
    }
}
