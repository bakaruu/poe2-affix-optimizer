package dev.bakaru.affixoptimizer.cli;

import dev.bakaru.affixoptimizer.pob.BuildStats;
import dev.bakaru.affixoptimizer.pob.LoadedBuild;
import dev.bakaru.affixoptimizer.pob.PobBridge;
import dev.bakaru.affixoptimizer.pob.PobBuild;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Phase 1 check from the command line:
 * <pre>java -jar target/poe2-affix-optimizer.jar --stats=my-build.txt</pre>
 * The file holds a PoB build code or the build XML. Prints DPS, effective HP and resistances, then exits.
 */
@Component
class StatsCommand implements ApplicationRunner {

    private final PobBridge pob;
    private final ConfigurableApplicationContext context;

    StatsCommand(PobBridge pob, ConfigurableApplicationContext context) {
        this.pob = pob;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        List<String> files = args.getOptionValues("stats");
        if (files == null || files.isEmpty()) {
            return;
        }
        int code = 0;
        for (String file : files) {
            try {
                LoadedBuild build = pob.load(PobBuild.parse(Files.readString(Path.of(file))));
                print(System.out, file, build);
            } catch (RuntimeException e) {
                System.err.println(file + ": " + e.getMessage());
                code = 1;
            }
        }
        int exit = code;
        System.exit(SpringApplication.exit(context, () -> exit));
    }

    static void print(PrintStream out, String name, LoadedBuild build) {
        BuildStats s = build.stats();
        out.println();
        out.println("== " + name + " ==");
        out.printf("%s %s, level %s, main skill: %s%n", nz(build.className()), nz(build.ascendancy()),
                build.level() == null ? "?" : build.level(), nz(build.mainSkill()));
        out.println("-- Offence");
        row(out, "DPS (used by the optimizer)", s, "DPS");
        row(out, "Full DPS", s, "FullDPS");
        row(out, "Combined DPS (main skill)", s, "CombinedDPS");
        row(out, "Hit DPS", s, "TotalDPS");
        row(out, "DoT DPS", s, "TotalDotDPS");
        out.println("-- Defence");
        row(out, "Life", s, "Life");
        row(out, "Energy Shield", s, "EnergyShield");
        row(out, "Mana", s, "Mana");
        row(out, "Spirit", s, "Spirit");
        row(out, "Armour", s, "Armour");
        row(out, "Evasion", s, "Evasion");
        row(out, "Effective HP", s, "TotalEHP");
        row(out, "Max hit taken (physical)", s, "PhysicalMaximumHitTaken");
        out.println("-- Resistances (total, capped)");
        for (String element : new String[]{"Fire", "Cold", "Lightning", "Chaos"}) {
            out.printf(Locale.ROOT, "  %-28s %8.0f%% (total %.0f%%, max %.0f%%)%n", element, s.get(element + "Resist"),
                    s.get(element + "ResistTotal"), s.has(element + "ResistMax") ? s.get(element + "ResistMax") : 75.0);
        }
        out.println("-- Attributes (have / need)");
        for (String a : new String[]{"Str", "Dex", "Int"}) {
            out.printf(Locale.ROOT, "  %-28s %8.0f / %.0f%n", a, s.get(a), s.get("Req" + a));
        }
    }

    private static void row(PrintStream out, String label, BuildStats s, String key) {
        if (s.has(key)) {
            out.printf(Locale.ROOT, "  %-28s %,12.1f%n", label, s.get(key));
        }
    }

    private static String nz(Object o) {
        return o == null ? "?" : o.toString();
    }
}
