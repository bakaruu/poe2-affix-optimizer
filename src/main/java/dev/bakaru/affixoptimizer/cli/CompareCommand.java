package dev.bakaru.affixoptimizer.cli;

import dev.bakaru.affixoptimizer.advisor.BuildComparer;
import dev.bakaru.affixoptimizer.advisor.CompareReport;
import dev.bakaru.affixoptimizer.pob.PobBuild;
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
 * Why another build is stronger than yours:
 * <pre>java -jar target/poe2-affix-optimizer.jar --compare=mine.txt --against=theirs.txt
 *     [--main-skill=10] [--their-main-skill=15]</pre>
 */
@Component
class CompareCommand implements ApplicationRunner {

    private final BuildComparer comparer;
    private final ConfigurableApplicationContext context;

    CompareCommand(BuildComparer comparer, ConfigurableApplicationContext context) {
        this.comparer = comparer;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        String mineFile = single(args, "compare");
        if (mineFile == null) {
            return;
        }
        int code = 0;
        try {
            String theirsFile = single(args, "against");
            if (theirsFile == null) {
                throw new IllegalArgumentException("--compare needs --against=<their build file>");
            }
            PobBuild mine = PobBuild.parse(Files.readString(Path.of(mineFile))).withMainSocketGroup(intArg(args, "main-skill"));
            PobBuild theirs = PobBuild.parse(Files.readString(Path.of(theirsFile)))
                    .withMainSocketGroup(intArg(args, "their-main-skill"));
            print(new PrintStream(System.out, true, StandardCharsets.UTF_8), comparer.compare(mine, theirs));
        } catch (RuntimeException e) {
            System.err.println(mineFile + ": " + e.getMessage());
            code = 1;
        }
        int exit = code;
        System.exit(SpringApplication.exit(context, () -> exit));
    }

    private static String single(ApplicationArguments args, String name) {
        List<String> values = args.getOptionValues(name);
        return values == null || values.isEmpty() ? null : values.getFirst();
    }

    private static Integer intArg(ApplicationArguments args, String name) {
        String v = single(args, name);
        return v == null ? null : Integer.valueOf(v);
    }

    static void print(PrintStream out, CompareReport r) {
        out.println();
        side(out, "Tu build", r.mine());
        side(out, "La otra", r.theirs());
        out.println();
        out.println("-- Cada parte suya, sola, en tu build (cuánto vale por sí misma)");
        r.alone().forEach(s -> step(out, s));
        out.println();
        out.println("-- Paso a paso hasta su build (los pasos suman el hueco entero)");
        r.path().forEach(s -> step(out, s));
        if (!r.gems().isEmpty()) {
            out.println();
            out.println("-- Gemas de la habilidad principal");
            r.gems().forEach(g -> out.println("  · " + g));
        }
        if (!r.items().isEmpty()) {
            out.println();
            out.println("-- Cada objeto suyo, solo, en tu build");
            r.items().forEach(i -> {
                out.printf(Locale.ROOT, "  %-12s %s%n", i.slot(), changes(i.changes()));
                out.println("               tuyo:  " + (i.yours() == null ? "(vacío)" : i.yours()));
                out.println("               suyo:  " + i.theirs());
            });
        }
        if (!r.notes().isEmpty()) {
            out.println();
            out.println("-- Notas");
            r.notes().forEach(n -> out.println("  * " + n));
        }
    }

    private static void side(PrintStream out, String title, CompareReport.Side s) {
        out.printf("== %s: %s %s, nivel %s, %s%n", title, s.className(), s.ascendancy(), s.level(), s.mainSkill());
        out.println("   " + s.numbers().entrySet().stream()
                .map(e -> String.format(Locale.ROOT, "%s %,.0f", e.getKey(), e.getValue()))
                .collect(Collectors.joining(" | ")));
    }

    private static void step(PrintStream out, CompareReport.Step s) {
        out.printf(Locale.ROOT, "  %-48s %5.0f%% del hueco de daño, %5.0f%% del de EHP  |  %s%n", s.what(),
                100 * s.dpsShare(), 100 * s.ehpShare(), changes(s.changes()));
    }

    private static String changes(Map<String, Double> changes) {
        if (changes.isEmpty()) {
            return "sin cambio";
        }
        return changes.entrySet().stream()
                .map(e -> String.format(Locale.ROOT, "%s %+.1f%%", e.getKey(), e.getValue()))
                .collect(Collectors.joining(", "));
    }
}
