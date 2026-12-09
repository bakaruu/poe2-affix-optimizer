package dev.bakaru.affixoptimizer.pob;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Talks to real PathOfBuilding-PoE2. Runs only after {@code scripts/setup-pob.sh} (it needs .pob/).
 * The sample build is a level 1 Ranger with Fireball and one ring, saved by PoB2 itself.
 */
@EnabledIf("pobInstalled")
class ProcessPobBridgeTest {

    static ProcessPobBridge bridge;
    static PobBuild build;
    static PobBuild flameblast;

    static boolean pobInstalled() {
        return Files.isExecutable(Path.of(".pob/bin/luajit"))
                && Files.isRegularFile(Path.of(".pob/PathOfBuilding-PoE2/src/HeadlessWrapper.lua"));
    }

    @BeforeAll
    static void start() throws IOException {
        PobProperties props = new PobProperties(PobProperties.Mode.PROCESS, ".pob/PathOfBuilding-PoE2",
                ".pob/bin/luajit", "pob-bridge/bridge.lua", ".pob/lib/?.so", 2, Duration.ofSeconds(120),
                Duration.ofSeconds(60));
        bridge = new ProcessPobBridge(props, JsonMapper.builder().build(), new SimpleMeterRegistry());
        try (var in = ProcessPobBridgeTest.class.getResourceAsStream("/builds/ranger-fireball-level1.xml")) {
            build = PobBuild.ofXml(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
        try (var in = ProcessPobBridgeTest.class.getResourceAsStream("/builds/sorceress-flameblast-level60.xml")) {
            flameblast = PobBuild.ofXml(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    @AfterAll
    static void stop() {
        if (bridge != null) {
            bridge.close();
        }
    }

    @Test
    void loadsTheBuild() {
        LoadedBuild loaded = bridge.load(build);

        assertThat(loaded.className()).isEqualTo("Ranger");
        assertThat(loaded.mainSkill()).isEqualTo("Fireball");
        assertThat(loaded.items()).containsKey("Ring 1");
        BuildStats s = loaded.stats();
        assertThat(s.dps()).isPositive();
        assertThat(s.totalEhp()).isPositive();
        assertThat(s.get("Life")).isEqualTo(97.0);
        assertThat(s.get("FireResist")).isEqualTo(-30.0);
        assertThat(s.get("ColdResist")).isEqualTo(-50.0);
        assertThat(s.get("FireResistMax")).isEqualTo(75.0);
    }

    @Test
    void evaluatesAnotherRing() {
        BuildStats s = bridge.evaluate(build, "Ring 1", """
                Rarity: Rare
                Test
                Gold Ring
                +80 to maximum Life
                +40% to Cold Resistance""");

        assertThat(s.get("Life")).isEqualTo(149.0);
        assertThat(s.get("ColdResist")).isEqualTo(-10.0);
        assertThat(s.get("FireResist")).isEqualTo(-50.0);
    }

    @Test
    void evaluatesAnEmptySlot() {
        BuildStats s = bridge.evaluate(build, "Ring 1", null);
        assertThat(s.get("FireResist")).isEqualTo(-50.0);
        assertThat(s.get("Life")).isLessThan(97.0);
    }

    @Test
    void badSlotIsAnError() {
        assertThatThrownBy(() -> bridge.evaluate(build, "Ring 9", "Rarity: Rare\nX\nGold Ring"))
                .isInstanceOf(PobException.class).hasMessageContaining("unknown slot");
        // the process survives a bad request
        assertThat(bridge.evaluate(build, "Ring 1", null).get("Life")).isPositive();
    }

    @Test
    void manyCallsAtOnceGiveTheSameAnswersAsOneByOne() throws Exception {
        List<String> items = IntStream.rangeClosed(1, 40)
                .mapToObj(i -> "Rarity: Rare\nT\nGold Ring\n+" + (i * 5) + " to maximum Life")
                .toList();
        List<Double> sequential = items.stream().map(item -> bridge.evaluate(build, "Ring 1", item).get("Life")).toList();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<BuildStats>> futures = items.stream()
                    .map(item -> executor.submit(() -> bridge.evaluate(build, "Ring 1", item)))
                    .toList();
            for (int i = 0; i < futures.size(); i++) {
                assertThat(futures.get(i).get().get("Life")).isEqualTo(sequential.get(i));
            }
        }
        assertThat(sequential.getLast()).isGreaterThan(sequential.getFirst());
        assertThat(bridge.readyWorkers()).isEqualTo(2);
    }

    @Test
    void listsSkillGroupsAndSwitchesTheMainSkill() {
        LoadedBuild loaded = bridge.load(flameblast);
        assertThat(loaded.mainSkill()).isEqualTo("Flameblast");
        assertThat(loaded.skills()).extracting(SkillGroup::activeSkill).containsExactly("Flameblast", "Fireball");
        assertThat(loaded.skills().getFirst().main()).isTrue();
        assertThat(loaded.skills().getFirst().gems()).filteredOn(SkillGroup.Gem::support).hasSize(3);
        assertThat(loaded.points().used()).isEqualTo(42);
        assertThat(loaded.points().available()).isGreaterThan(42);

        LoadedBuild fireball = bridge.load(flameblast.withMainSocketGroup(2));
        assertThat(fireball.mainSkill()).isEqualTo("Fireball");
        assertThat(fireball.skills().get(1).main()).isTrue();
        assertThat(fireball.stats().dps()).isNotEqualTo(loaded.stats().dps());
    }

    @Test
    void passiveWhatIfs() {
        PassiveReport tree = bridge.passives(flameblast, 3);
        assertThat(tree.base().dps()).isPositive();
        assertThat(tree.add()).isNotEmpty().allMatch(n -> n.distance() >= 1 && n.distance() <= 3);
        assertThat(tree.add()).allMatch(n -> n.path().size() == n.distance() - 1);
        // a spell damage node next to the tree adds damage
        assertThat(tree.add()).anyMatch(n -> n.stats().stream().anyMatch(s -> s.contains("increased Spell Damage"))
                && n.result().dps() > tree.base().dps());
        assertThat(tree.remove()).isNotEmpty().allMatch(n -> n.distance() == 0);
    }

    @Test
    void supportWhatIfs() {
        SupportReport gems = bridge.supports(flameblast, null);
        assertThat(gems.activeSkill()).isEqualTo("Flameblast");
        assertThat(gems.supports()).extracting(SupportReport.CurrentSupport::name)
                .containsExactly("Controlled Destruction", "Fire Penetration I", "Magnified Area I");
        SupportReport.CurrentSupport pen = gems.supports().get(1);
        // fire penetration helps a fire skill: without it there is less damage
        assertThat(pen.without().dps()).isLessThan(gems.base().dps());
        assertThat(pen.swaps()).hasSizeGreaterThan(20)
                .noneMatch(o -> o.name().equals("Controlled Destruction"));
        // the gems are put back: the build is unchanged afterwards
        assertThat(bridge.load(flameblast).stats().dps()).isEqualTo(gems.base().dps());
        assertThat(bridge.supports(flameblast, 1).base().dps()).isEqualTo(gems.base().dps());
    }

    @Test
    void comparesTwoBuildsPartByPart() {
        // the same build ten levels higher: only the level differs
        String xml = PobXml.withBuildAttribute(flameblast.xml(), "level", "70");
        PobBuild stronger = PobBuild.ofXml(xml);
        var report = new dev.bakaru.affixoptimizer.advisor.BuildComparer(bridge).compare(flameblast, stronger);

        assertThat(report.mine().mainSkill()).isEqualTo("Flameblast");
        assertThat(report.theirs().level()).isEqualTo(70);
        assertThat(report.alone()).extracting(dev.bakaru.affixoptimizer.advisor.CompareReport.Step::what)
                .anyMatch(w -> w.startsWith("Nivel del personaje"));
        // config, gems, tree and gear are identical: those steps change nothing
        assertThat(report.path()).allMatch(s -> s.changes().isEmpty());
        assertThat(report.items()).isEmpty();
        assertThat(report.gems()).isEmpty();
    }
}
