package dev.bakaru.affixoptimizer.api;

import dev.bakaru.affixoptimizer.api.ApiModels.OptimizeBody;
import dev.bakaru.affixoptimizer.item.Affix;
import dev.bakaru.affixoptimizer.jobs.Job;
import dev.bakaru.affixoptimizer.jobs.JobService;
import dev.bakaru.affixoptimizer.moddata.ModDataRepository;
import dev.bakaru.affixoptimizer.optimizer.AffixOptimizer;
import dev.bakaru.affixoptimizer.optimizer.OptimizeResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@Tag(name = "Optimizer", description = "Best prefixes and suffixes for one slot")
public class OptimizerController {

    private final AffixOptimizer optimizer;
    private final JobService jobs;
    private final ModDataRepository modData;

    public OptimizerController(AffixOptimizer optimizer, JobService jobs, ModDataRepository modData) {
        this.optimizer = optimizer;
        this.jobs = jobs;
        this.modData = modData;
    }

    @PostMapping("/optimize")
    @Operation(summary = "Optimise one slot and wait for the answer")
    public OptimizeResult optimize(@Valid @RequestBody OptimizeBody body) {
        return optimizer.optimize(body.toRequest());
    }

    @PostMapping("/jobs")
    @Operation(summary = "Optimise one slot in the background; poll GET /api/jobs/{id}")
    public ResponseEntity<Job> submit(@Valid @RequestBody OptimizeBody body) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(jobs.submit(body.toRequest()));
    }

    @GetMapping("/jobs/{id}")
    @Operation(summary = "State and result of a background optimisation")
    public ResponseEntity<Job> job(@PathVariable String id) {
        return ResponseEntity.of(jobs.get(id));
    }

    @GetMapping("/moddata")
    @Operation(summary = "Item classes with mod data: their slots, bases and data version")
    public List<Map<String, Object>> pools() {
        return modData.pools().stream()
                .map(p -> Map.<String, Object>of("itemClass", p.itemClass(), "slots", p.slots(), "bases", p.bases(),
                        "gameVersion", p.gameVersion(), "affixTiers", p.affixes().size()))
                .toList();
    }

    @GetMapping("/moddata/{baseType}")
    @Operation(summary = "The candidate pool: best tier of each mod group for a base at an item level")
    public List<Affix> candidates(@PathVariable String baseType, @RequestParam(defaultValue = "82") int itemLevel) {
        return modData.topTiers(baseType, itemLevel);
    }
}
