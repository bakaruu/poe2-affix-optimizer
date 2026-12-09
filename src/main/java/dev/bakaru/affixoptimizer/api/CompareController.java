package dev.bakaru.affixoptimizer.api;

import dev.bakaru.affixoptimizer.advisor.BuildComparer;
import dev.bakaru.affixoptimizer.advisor.CompareReport;
import dev.bakaru.affixoptimizer.pob.PobBuild;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Tag(name = "Advisor", description = "What to change in the whole build: passive tree, support gems")
public class CompareController {

    private final BuildComparer comparer;

    public CompareController(BuildComparer comparer) {
        this.comparer = comparer;
    }

    public record CompareBody(
            @Schema(description = "Your build: PoB code or XML") @NotBlank String mine,
            @Schema(description = "Skill group of yours to compare (1-based)") @Min(1) Integer mineMainSkillGroup,
            @Schema(description = "The other build: PoB code or XML") @NotBlank String theirs,
            @Schema(description = "Skill group of theirs to compare (1-based)") @Min(1) Integer theirsMainSkillGroup) {
    }

    @PostMapping("/compare")
    @Operation(summary = "Explain why another build is stronger: each part of theirs (config, gems, tree, gear, "
            + "each item) measured in your build")
    public CompareReport compare(@Valid @RequestBody CompareBody body) {
        return comparer.compare(PobBuild.parse(body.mine()).withMainSocketGroup(body.mineMainSkillGroup()),
                PobBuild.parse(body.theirs()).withMainSocketGroup(body.theirsMainSkillGroup()));
    }
}
