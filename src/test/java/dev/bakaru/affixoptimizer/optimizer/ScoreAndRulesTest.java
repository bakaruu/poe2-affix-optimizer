package dev.bakaru.affixoptimizer.optimizer;

import dev.bakaru.affixoptimizer.pob.BuildStats;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class ScoreAndRulesTest {

    @Test
    void scoreIsWeightedPercentChange() {
        BuildStats base = new BuildStats(Map.of("DPS", 1000.0, "TotalEHP", 5000.0, "Life", 2000.0));
        BuildStats next = new BuildStats(Map.of("DPS", 1100.0, "TotalEHP", 5000.0, "Life", 2000.0));

        assertThat(ScoreWeights.GLASS_CANNON.score(base, next)).isCloseTo(0.10, within(1e-9));
        assertThat(ScoreWeights.BALANCED.score(base, next)).isCloseTo(0.06, within(1e-9));
        assertThat(ScoreWeights.TANKY.score(base, base)).isZero();
    }

    @Test
    void profilesByName() {
        assertThat(ScoreWeights.profile("Glass-Cannon")).isEqualTo(ScoreWeights.GLASS_CANNON);
        assertThat(ScoreWeights.profile(null)).isEqualTo(ScoreWeights.BALANCED);
        assertThatThrownBy(() -> ScoreWeights.profile("yolo")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ScoreWeights(0, 0, 0, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void gapCountsMissingResistanceAndAttributes() {
        BuildStats stats = new BuildStats(Map.of(
                "FireResist", 75.0, "ColdResist", 60.0, "LightningResist", 70.0, "ChaosResist", -10.0,
                "Str", 100.0, "ReqStr", 120.0, "Dex", 50.0, "ReqDex", 10.0));

        assertThat(new HardRules(0, true).gap(stats)).isEqualTo(15 + 5 + 10 + 20);
        assertThat(new HardRules(0, false).gap(stats)).isEqualTo(15 + 5 + 10);
        assertThat(new HardRules(20, false).gap(stats)).isEqualTo(15 + 5 + 30);
    }

    @Test
    void usesPobResistCapWhenKnown() {
        BuildStats stats = new BuildStats(Map.of("FireResist", 76.0, "FireResistMax", 78.0,
                "ColdResist", 75.0, "LightningResist", 75.0));
        assertThat(HardRules.DEFAULT.gap(stats)).isEqualTo(2.0);
    }
}
