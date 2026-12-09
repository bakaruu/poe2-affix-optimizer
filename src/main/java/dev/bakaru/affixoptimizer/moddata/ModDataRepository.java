package dev.bakaru.affixoptimizer.moddata;

import dev.bakaru.affixoptimizer.item.Affix;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Loads the affix pools from {@code classpath:moddata/*.json} once at startup. */
@Component
public class ModDataRepository {

    private final List<ModPool> pools;

    @Autowired
    public ModDataRepository(JsonMapper jsonMapper) {
        this(loadAll(jsonMapper));
    }

    public ModDataRepository(List<ModPool> pools) {
        this.pools = List.copyOf(pools);
    }

    public List<ModPool> pools() {
        return pools;
    }

    public Optional<ModPool> poolForBase(String baseType) {
        return pools.stream().filter(p -> p.bases().contains(baseType)).findFirst();
    }

    /**
     * The best tier of each mod group that can roll on the base at the item level.
     */
    public List<Affix> topTiers(String baseType, int itemLevel) {
        ModPool pool = poolForBase(baseType)
                .orElseThrow(() -> new IllegalArgumentException("no mod data for base type '" + baseType
                        + "'. Known bases: " + pools.stream().flatMap(p -> p.bases().stream()).toList()));
        Map<String, Affix> best = new LinkedHashMap<>();
        pool.affixes().stream()
                .filter(a -> a.minLevel() <= itemLevel)
                .sorted(Comparator.comparingInt(Affix::tier))
                .forEach(a -> best.putIfAbsent(a.group(), a));
        return new ArrayList<>(best.values());
    }

    private static List<ModPool> loadAll(JsonMapper jsonMapper) {
        try {
            Resource[] resources = new PathMatchingResourcePatternResolver().getResources("classpath*:moddata/*.json");
            List<ModPool> pools = new ArrayList<>();
            for (Resource resource : resources) {
                try (InputStream in = resource.getInputStream()) {
                    pools.add(jsonMapper.readValue(in, ModPool.class));
                }
            }
            return pools;
        } catch (IOException e) {
            throw new UncheckedIOException("could not read mod data", e);
        }
    }
}
