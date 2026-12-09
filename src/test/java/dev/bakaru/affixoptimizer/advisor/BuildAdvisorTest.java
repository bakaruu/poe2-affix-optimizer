package dev.bakaru.affixoptimizer.advisor;

import dev.bakaru.affixoptimizer.optimizer.HardRules;
import dev.bakaru.affixoptimizer.optimizer.ScoreWeights;
import dev.bakaru.affixoptimizer.pob.FakePobBridge;
import dev.bakaru.affixoptimizer.pob.PobBuild;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BuildAdvisorTest {

    private final BuildAdvisor advisor = new BuildAdvisor(new FakePobBridge());
    private final PobBuild build = PobBuild.ofXml("<PathOfBuilding2/>");

    private AdviceReport advise(ScoreWeights weights, double maxEhpLoss) {
        return advisor.advise(new AdviceRequest(build, weights, HardRules.DEFAULT, maxEhpLoss, 5, null, 20));
    }

    @Test
    void ranksTreeAndGemsTogether() {
        AdviceReport r = advise(ScoreWeights.BALANCED, 0.03);

        assertThat(r.mainSkill()).isEqualTo("Fake Fire Arrow");
        assertThat(r.skills()).hasSize(2);
        assertThat(r.top()).isNotEmpty()
                .isSortedAccordingTo((a, b) -> Double.compare(b.efficiency(), a.efficiency()));
        assertThat(r.top()).extracting(Upgrade::kind).contains(Upgrade.Kind.PASSIVE, Upgrade.Kind.SUPPORT);
        assertThat(r.top()).allMatch(Upgrade::recommended);
        // the fire notable is 3 points away: the path costs 3 points, and the "why" lists its stats
        Upgrade notable = find(r.passives(), "Fake Fire Notable");
        assertThat(notable.cost().passivePoints()).isEqualTo(3);
        assertThat(notable.efficiency()).isEqualTo(notable.score() / 3, org.assertj.core.data.Offset.offset(1e-12));
        assertThat(notable.why()).anyMatch(w -> w.contains("30% increased Fire Damage"));
    }

    @Test
    void resistancesBelowTheCapCountExtra() {
        AdviceReport r = advise(ScoreWeights.GLASS_CANNON, 0.03);
        // no damage at all, but it closes 15 points of missing lightning resistance
        Upgrade res = find(r.passives(), "Fake Resist Node");
        assertThat(res.score()).isGreaterThan(0.05);
        assertThat(res.why()).anyMatch(w -> w.contains("Cierra 15 puntos"));
    }

    @Test
    void supportSwapsExplainWhatTheOldGemGave() {
        AdviceReport r = advise(ScoreWeights.BALANCED, 0.03);

        Upgrade best = r.supports().getFirst();
        assertThat(best.kind()).isEqualTo(Upgrade.Kind.SUPPORT);
        assertThat(best.why()).anyMatch(w -> w.contains("ahora aporta"));
        Upgrade lineage = r.supports().stream().filter(u -> u.title().contains("Lineage")).findFirst().orElseThrow();
        assertThat(lineage.cost().currency()).isNull();
        assertThat(lineage.warnings()).anyMatch(w -> w.contains("lineage"));
        assertThat(r.supportValue()).extracting(AdviceReport.SupportValue::name)
                .containsExactly("Fake Damage Support", "Fake Utility Support");
        assertThat(r.supportValue().getFirst().changes().get("DPS")).isNegative();
    }

    @Test
    void topNeverRepeatsTheSameSwap() {
        AdviceReport r = advise(ScoreWeights.BALANCED, 0.03);
        List<String> givenUp = r.top().stream().filter(u -> u.kind() == Upgrade.Kind.SUPPORT)
                .map(u -> u.title().split("«|»")[1]).toList();
        assertThat(givenUp).doesNotHaveDuplicates();
        List<String> taken = r.top().stream().filter(u -> u.kind() == Upgrade.Kind.SUPPORT)
                .map(u -> u.title().split("«|»")[3]).toList();
        assertThat(taken).doesNotHaveDuplicates();
    }

    @Test
    void defenceIsAFloor() {
        // pure damage weights, and no effective HP may be lost: a respec that costs defence is never recommended
        AdviceReport r = advise(ScoreWeights.GLASS_CANNON, 0.0);
        assertThat(r.passives()).filteredOn(u -> u.kind() == Upgrade.Kind.RESPEC)
                .allMatch(u -> !u.title().contains("Fake Evasion Node") || u.warnings().isEmpty());
        assertThat(r.top()).noneMatch(u -> u.title().contains("Fake Evasion Node"));
        // taking out the fire resistance leaf would open a gap under the cap: no respec uses it
        assertThat(r.passives()).noneMatch(u -> u.title().contains("Fake Fire Res Node"));
    }

    @Test
    void notesUnspentPoints() {
        AdviceReport r = advise(ScoreWeights.BALANCED, 0.03);
        assertThat(r.points().unspent()).isEqualTo(2);
        assertThat(r.notes()).anyMatch(n -> n.contains("2 puntos de pasiva sin gastar"));
        // with points to spend, refunding is not worth it: no respec in the overall list
        assertThat(r.top()).noneMatch(u -> u.kind() == Upgrade.Kind.RESPEC);
    }

    private static Upgrade find(List<Upgrade> list, String name) {
        return list.stream().filter(u -> u.title().contains(name)).findFirst()
                .orElseThrow(() -> new AssertionError(name + " not in " + list.stream().map(Upgrade::title).toList()));
    }
}
