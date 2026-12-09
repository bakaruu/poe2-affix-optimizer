package dev.bakaru.affixoptimizer.cli;

import dev.bakaru.affixoptimizer.advisor.AdviceReport;
import dev.bakaru.affixoptimizer.advisor.AdviceRequest;
import dev.bakaru.affixoptimizer.advisor.BuildAdvisor;
import dev.bakaru.affixoptimizer.advisor.Upgrade;
import dev.bakaru.affixoptimizer.optimizer.HardRules;
import dev.bakaru.affixoptimizer.optimizer.ScoreWeights;
import dev.bakaru.affixoptimizer.pob.PobBuild;
import dev.bakaru.affixoptimizer.pob.SkillGroup;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The whole-build advisor from the command line:
 * <pre>java -jar target/poe2-affix-optimizer.jar --advise=my-build.txt [--main-skill=10] [--profile=balanced]
 *     [--max-ehp-loss=0.03] [--max-distance=5]</pre>
 * Prints the ranked upgrades (passive tree, respecs, support gems) with why each one helps, then exits.
 */
@Component
class AdviseCommand implements ApplicationRunner {

    private final BuildAdvisor advisor;
    private final ConfigurableApplicationContext context;

    AdviseCommand(BuildAdvisor advisor, ConfigurableApplicationContext context) {
        this.advisor = advisor;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        String file = single(args, "advise");
        if (file == null) {
            return;
        }
        int code = 0;
        try {
            String mainSkill = single(args, "main-skill");
            String loss = single(args, "max-ehp-loss");
            String distance = single(args, "max-distance");
            PobBuild build = PobBuild.parse(Files.readString(Path.of(file)))
                    .withMainSocketGroup(mainSkill == null ? null : Integer.valueOf(mainSkill));
            AdviceRequest req = new AdviceRequest(build, ScoreWeights.profile(single(args, "profile")),
                    HardRules.DEFAULT, loss == null ? AdviceRequest.DEFAULT_MAX_EHP_LOSS : Double.parseDouble(loss),
                    distance == null ? 0 : Integer.parseInt(distance), null, 0);
            print(new PrintStream(System.out, true, StandardCharsets.UTF_8), file, advisor.advise(req));
        } catch (RuntimeException e) {
            System.err.println(file + ": " + e.getMessage());
            code = 1;
        }
        int exit = code;
        System.exit(SpringApplication.exit(context, () -> exit));
    }

    private static String single(ApplicationArguments args, String name) {
        List<String> values = args.getOptionValues(name);
        return values == null || values.isEmpty() ? null : values.getFirst();
    }

    static void print(PrintStream out, String name, AdviceReport r) {
        out.println();
        out.println("== " + name + " ==");
        out.printf("%s %s, nivel %s. Daño calculado para: %s%n", nz(r.className()), nz(r.ascendancy()),
                r.level() == null ? "?" : r.level(), nz(r.mainSkill()));
        if (r.points() != null) {
            out.printf("Puntos de pasiva: %d de %d%n", r.points().used(), r.points().available());
        }
        out.println("-- Grupos de habilidades (--main-skill=N para elegir otro)");
        for (SkillGroup g : r.skills()) {
            out.printf("  %s%2d  %s%s%n", g.main() ? "*" : " ", g.index(), nz(g.activeSkill()),
                    g.gems().stream().filter(SkillGroup.Gem::support).map(SkillGroup.Gem::name)
                            .collect(Collectors.joining(", ", " [", "]")));
        }
        out.println("-- Ahora");
        r.current().forEach((k, v) -> out.printf(Locale.ROOT, "  %-28s %,14.2f%n", k, v));
        section(out, "Lo mejor para cambiar (todo junto)", r.top());
        section(out, "Árbol de pasivas", r.passives());
        section(out, "Gemas de soporte", r.supports());
        if (!r.supportValue().isEmpty()) {
            out.println();
            out.println("-- Lo que aporta cada soporte ahora (cambio si lo quitas)");
            r.supportValue().forEach(v -> {
                out.printf("  %-30s %s%n", v.name(), changes(v.changes()));
                v.utility().forEach(line -> out.println("      ~ " + line));
            });
        }
        section(out, "Utilidad (no sube la puntuación, pero se nota jugando)", r.utility());
        if (!r.notes().isEmpty()) {
            out.println();
            out.println("-- Notas");
            r.notes().forEach(n -> out.println("  * " + n));
        }
    }

    private static void section(PrintStream out, String title, List<Upgrade> upgrades) {
        out.println();
        out.println("-- " + title);
        if (upgrades.isEmpty()) {
            out.println("  (nada que mejore)");
            return;
        }
        int i = 1;
        for (Upgrade u : upgrades) {
            out.printf(Locale.ROOT, "%2d. %s%s%n", i++, u.title(), u.recommended() ? "" : "  [NO RECOMENDADO]");
            out.printf(Locale.ROOT, "    puntuación %+.2f%%  |  %s  |  coste: %s%n", 100 * u.score(),
                    changes(u.changes()), cost(u.cost()));
            u.why().forEach(w -> out.println("    · " + w));
            u.utility().forEach(w -> out.println("    ~ " + w));
            u.warnings().forEach(w -> out.println("    ! " + w));
        }
    }

    private static String changes(Map<String, Double> changes) {
        if (changes.isEmpty()) {
            return "sin cambio en daño/defensa";
        }
        return changes.entrySet().stream()
                .map(e -> String.format(Locale.ROOT, "%s %+.1f%%", e.getKey(), e.getValue()))
                .collect(Collectors.joining(", "));
    }

    private static String cost(Upgrade.Cost c) {
        StringBuilder sb = new StringBuilder();
        if (c.passivePoints() > 0) {
            sb.append(c.passivePoints()).append(c.passivePoints() == 1 ? " punto" : " puntos");
        }
        if (c.refunds() > 0) {
            sb.append(sb.isEmpty() ? "" : ", ").append(c.refunds()).append(" respec");
        }
        sb.append(sb.isEmpty() ? "" : ", ").append(c.currency() == null ? "precio por mirar en trade" : c.currency() + " div");
        return sb.toString();
    }

    private static String nz(Object o) {
        return o == null ? "?" : o.toString();
    }
}
