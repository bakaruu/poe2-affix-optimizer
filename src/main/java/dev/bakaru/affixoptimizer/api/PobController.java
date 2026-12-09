package dev.bakaru.affixoptimizer.api;

import dev.bakaru.affixoptimizer.api.ApiModels.BuildRequest;
import dev.bakaru.affixoptimizer.api.ApiModels.EvaluateRequest;
import dev.bakaru.affixoptimizer.api.ApiModels.EvaluateResponse;
import dev.bakaru.affixoptimizer.pob.BuildStats;
import dev.bakaru.affixoptimizer.pob.LoadedBuild;
import dev.bakaru.affixoptimizer.pob.PobBridge;
import dev.bakaru.affixoptimizer.pob.PobBuild;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/pob")
@Tag(name = "PoB", description = "Direct calculations with Path of Building")
public class PobController {

    private final PobBridge pob;

    public PobController(PobBridge pob) {
        this.pob = pob;
    }

    @PostMapping("/stats")
    @Operation(summary = "Load a build and return what PoB calculates for it (DPS, EHP, resistances...)")
    public LoadedBuild stats(@Valid @RequestBody BuildRequest body) {
        return pob.load(body.toBuild());
    }

    @PostMapping("/evaluate")
    @Operation(summary = "Put an item in a slot and compare the build's stats with its current item")
    public EvaluateResponse evaluate(@Valid @RequestBody EvaluateRequest body) {
        PobBuild build = PobBuild.parse(body.build()).withMainSocketGroup(body.mainSkillGroup());
        BuildStats current = pob.load(build).stats();
        String item = body.item() == null || body.item().isBlank() ? null : body.item();
        BuildStats withItem = pob.evaluate(build, body.slot(), item);
        return new EvaluateResponse(current.values(), withItem.values(), current.diff(withItem));
    }
}
