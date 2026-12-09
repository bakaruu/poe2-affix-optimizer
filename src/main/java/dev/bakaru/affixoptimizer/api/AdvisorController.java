package dev.bakaru.affixoptimizer.api;

import dev.bakaru.affixoptimizer.advisor.AdviceReport;
import dev.bakaru.affixoptimizer.advisor.BuildAdvisor;
import dev.bakaru.affixoptimizer.api.ApiModels.AdviseBody;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Tag(name = "Advisor", description = "What to change in the whole build: passive tree, support gems")
public class AdvisorController {

    private final BuildAdvisor advisor;

    public AdvisorController(BuildAdvisor advisor) {
        this.advisor = advisor;
    }

    @PostMapping("/advise")
    @Operation(summary = "Rank every change PoB can measure (passive nodes, respecs, support gems), best first, "
            + "with why each one helps and what it breaks")
    public AdviceReport advise(@Valid @RequestBody AdviseBody body) {
        return advisor.advise(body.toRequest());
    }
}
