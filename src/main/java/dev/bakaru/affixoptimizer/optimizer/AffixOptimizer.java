package dev.bakaru.affixoptimizer.optimizer;

import dev.bakaru.affixoptimizer.item.Affix;
import dev.bakaru.affixoptimizer.item.AffixType;
import dev.bakaru.affixoptimizer.item.Item;
import dev.bakaru.affixoptimizer.moddata.ModDataRepository;
import dev.bakaru.affixoptimizer.moddata.ModPool;
import dev.bakaru.affixoptimizer.optimizer.HardRules.RuleCheck;
import dev.bakaru.affixoptimizer.optimizer.OptimizeResult.ChosenMod;
import dev.bakaru.affixoptimizer.pob.BuildStats;
import dev.bakaru.affixoptimizer.pob.LoadedBuild;
import dev.bakaru.affixoptimizer.pob.PobBridge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Finds the best prefixes and suffixes for one slot. PoB calculates every number; this class only decides which
 * items to try. Steps (see the project plan):
 * <ol>
 *   <li>baseline: the build with its current item</li>
 *   <li>candidate pool: top tier of every mod group that rolls on the base at the item level</li>
 *   <li>score each mod alone; the best {@code shortlistSize} prefixes and suffixes, plus any mod that closes a
 *       hard-rule gap, make the shortlist</li>
 *   <li>fill the item one mod at a time, each step taking the mod that leaves the smallest rule gap, then the
 *       highest score</li>
 *   <li>local search: swap each chosen mod for an unused one while that helps</li>
 *   <li>each mod's share of the gain, by taking it out again</li>
 * </ol>
 * Each step sends all its PoB calculations at once on virtual threads; the PoB bridge decides how many run in
 * parallel.
 */
@Service
public class AffixOptimizer {

    private static final Logger log = LoggerFactory.getLogger(AffixOptimizer.class);
    private static final double EPS = 1e-6;
    private static final int MAX_SWAP_ROUNDS = 6;
    private static final List<String> KEY_STATS = List.of("DPS", "TotalEHP", "Life", "EnergyShield", "Mana",
            "Armour", "Evasion", "FireResist", "ColdResist", "LightningResist", "ChaosResist", "Str", "Dex", "Int");

    private final PobBridge pob;
    private final ModDataRepository modData;

    public AffixOptimizer(PobBridge pob, ModDataRepository modData) {
        this.pob = pob;
        this.modData = modData;
    }

    public OptimizeResult optimize(OptimizeRequest req) {
        long start = System.nanoTime();
        ModPool pool = modData.poolForBase(req.baseType()).orElseThrow(() -> new IllegalArgumentException(
                "no mod data for base type '" + req.baseType() + "'"));
        if (!pool.slots().contains(req.slot())) {
            throw new IllegalArgumentException("a " + pool.itemClass() + " goes in " + pool.slots()
                    + ", not in '" + req.slot() + "'");
        }
        Run run = new Run(req);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            run.executor = executor;
            return run.execute(start);
        }
    }

    private final class Run {
        final OptimizeRequest req;
        final AtomicInteger calls = new AtomicInteger();
        ExecutorService executor;
        BuildStats baseline;

        Run(OptimizeRequest req) {
            this.req = req;
        }

        OptimizeResult execute(long start) {
            // 1. baseline
            LoadedBuild loaded = pob.load(req.build());
            baseline = loaded.stats();

            // 2. candidate pool
            List<Affix> candidates = modData.topTiers(req.baseType(), req.itemLevel());
            Item empty = Item.empty(req.baseType(), req.itemLevel());

            // 3. each mod alone
            List<Item> singles = new ArrayList<>();
            singles.add(empty);
            candidates.forEach(a -> singles.add(empty.with(a)));
            List<Tried> tried = evaluateAll(singles);
            Tried emptyTried = tried.getFirst();
            Map<Affix, Double> scoreAlone = new LinkedHashMap<>();
            List<Tried> singleResults = tried.subList(1, tried.size());
            for (int i = 0; i < candidates.size(); i++) {
                scoreAlone.put(candidates.get(i), singleResults.get(i).score());
            }
            List<Affix> shortlist = new ArrayList<>();
            shortlist.addAll(shortlist(candidates, singleResults, emptyTried, AffixType.PREFIX));
            shortlist.addAll(shortlist(candidates, singleResults, emptyTried, AffixType.SUFFIX));
            log.debug("shortlist: {}", shortlist.stream().map(Affix::id).toList());

            // 4. fill one mod at a time
            Tried current = emptyTried;
            while (true) {
                Item item = current.item();
                List<Item> next = shortlist.stream().filter(item::canAdd).map(item::with).toList();
                if (next.isEmpty()) {
                    break;
                }
                Tried best = best(evaluateAll(next));
                if (!better(best, current)) {
                    break;
                }
                current = best;
            }

            // 5. local search
            for (int round = 0; round < MAX_SWAP_ROUNDS; round++) {
                Item item = current.item();
                List<Item> swaps = new ArrayList<>();
                for (Affix chosen : item.affixes()) {
                    Item without = item.without(chosen);
                    for (Affix other : shortlist) {
                        if (other.type() == chosen.type() && !item.affixes().contains(other) && without.canAdd(other)) {
                            swaps.add(without.with(other));
                        }
                    }
                }
                if (swaps.isEmpty()) {
                    break;
                }
                Tried best = best(evaluateAll(swaps));
                if (!better(best, current)) {
                    break;
                }
                current = best;
            }

            // 6. shares
            Tried finalTried = current;
            List<Affix> chosen = finalTried.item().affixes();
            List<Tried> leaveOneOut = evaluateAll(chosen.stream().map(a -> finalTried.item().without(a)).toList());
            double[] contribution = new double[chosen.size()];
            double positive = 0;
            for (int i = 0; i < chosen.size(); i++) {
                contribution[i] = finalTried.score() - leaveOneOut.get(i).score();
                positive += Math.max(0, contribution[i]);
            }
            List<ChosenMod> mods = new ArrayList<>();
            for (int i = 0; i < chosen.size(); i++) {
                Affix a = chosen.get(i);
                double share = positive > 0 ? Math.max(0, contribution[i]) / positive : 0;
                mods.add(new ChosenMod(a.id(), a.group(), a.type(), a.tier(), a.text(), round(scoreAlone.getOrDefault(a, 0.0)), round(share)));
            }
            mods.sort(Comparator.comparing(ChosenMod::type).thenComparing(Comparator.comparingDouble(ChosenMod::share).reversed()));

            List<RuleCheck> baseRules = req.rules().check(baseline);
            List<RuleCheck> newRules = req.rules().check(finalTried.stats());
            List<String> broken = new ArrayList<>();
            for (int i = 0; i < newRules.size(); i++) {
                if (baseRules.get(i).met() && !newRules.get(i).met()) {
                    broken.add(newRules.get(i).rule());
                }
            }
            return new OptimizeResult(finalTried.item().toPobText(), req.slot(), loaded.mainSkill(),
                    round(finalTried.score()), keyStats(baseline), keyStats(finalTried.stats()),
                    baseline.diff(finalTried.stats()), mods, newRules, broken, calls.get(),
                    (System.nanoTime() - start) / 1_000_000);
        }

        /** Top N of one type by score, plus every mod of that type that closes part of a rule gap on its own. */
        List<Affix> shortlist(List<Affix> candidates, List<Tried> singles, Tried empty, AffixType type) {
            List<Integer> idx = new ArrayList<>();
            for (int i = 0; i < candidates.size(); i++) {
                if (candidates.get(i).type() == type) {
                    idx.add(i);
                }
            }
            idx.sort(Comparator.comparingDouble((Integer i) -> singles.get(i).score()).reversed());
            List<Affix> result = new ArrayList<>();
            for (int k = 0; k < idx.size(); k++) {
                int i = idx.get(k);
                boolean top = k < req.shortlistSize() && singles.get(i).score() > empty.score() + EPS;
                boolean closesGap = singles.get(i).gap() < empty.gap() - EPS;
                if (top || closesGap) {
                    result.add(candidates.get(i));
                }
            }
            return result;
        }

        List<Tried> evaluateAll(List<Item> items) {
            List<Future<BuildStats>> futures = items.stream()
                    .map(item -> executor.submit(() -> {
                        calls.incrementAndGet();
                        return pob.evaluate(req.build(), req.slot(), item.toPobText());
                    }))
                    .toList();
            List<Tried> result = new ArrayList<>(items.size());
            for (int i = 0; i < items.size(); i++) {
                BuildStats stats = join(futures.get(i));
                result.add(new Tried(items.get(i), stats, req.weights().score(baseline, stats), req.rules().gap(stats)));
            }
            return result;
        }

        Tried best(List<Tried> options) {
            Tried best = null;
            for (Tried t : options) {
                if (best == null || better(t, best)) {
                    best = t;
                }
            }
            return best;
        }
    }

    /** Smaller rule gap wins; with the same gap, higher score wins. */
    static boolean better(Tried a, Tried b) {
        if (Math.abs(a.gap() - b.gap()) > EPS) {
            return a.gap() < b.gap();
        }
        return a.score() > b.score() + EPS;
    }

    private static BuildStats join(Future<BuildStats> future) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted", e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException re) {
                throw re;
            }
            throw new IllegalStateException(e.getCause());
        }
    }

    private static Map<String, Double> keyStats(BuildStats stats) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (String key : KEY_STATS) {
            if (stats.has(key)) {
                out.put(key, round(stats.get(key)));
            }
        }
        return out;
    }

    private static double round(double v) {
        return Math.round(v * 10000) / 10000.0;
    }

    record Tried(Item item, BuildStats stats, double score, double gap) {
    }
}
