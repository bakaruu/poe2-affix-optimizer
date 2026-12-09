package dev.bakaru.affixoptimizer.api;

import dev.bakaru.affixoptimizer.optimizer.HardRules;
import dev.bakaru.affixoptimizer.optimizer.OptimizeRequest;
import dev.bakaru.affixoptimizer.optimizer.ScoreWeights;
import dev.bakaru.affixoptimizer.pob.PobBuild;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import java.util.Map;

/** Request and response bodies of the REST API. */
public final class ApiModels {

    private ApiModels() {
    }

    public record BuildRequest(
            @Schema(description = "PoB build code (PoB > Import/Export Build > Export) or the build XML")
            @NotBlank String build) {
    }

    public record EvaluateRequest(
            @Schema(description = "PoB build code or build XML") @NotBlank String build,
            @Schema(description = "PoB slot name", example = "Ring 1") @NotBlank String slot,
            @Schema(description = "Item text (Ctrl+C in game, or PoB's item text). Leave out for an empty slot.",
                    example = "Rarity: Rare\nTest Ring\nGold Ring\n+80 to maximum Life\n+40% to Cold Resistance")
            String item) {
    }

    public record EvaluateResponse(Map<String, Double> current, Map<String, Double> withItem,
                                   Map<String, Double> changes) {
    }

    public record OptimizeBody(
            @Schema(description = "PoB build code or build XML") @NotBlank String build,
            @Schema(example = "Ring 1") @NotBlank String slot,
            @Schema(example = "Gold Ring") @NotBlank String baseType,
            @Schema(example = "82") @Min(1) @Max(100) int itemLevel,
            @Schema(description = "glass_cannon, balanced or tanky; ignored when weights are given", example = "balanced")
            String profile,
            @Schema(description = "Your own score weights instead of a profile") Weights weights,
            @Schema(description = "Chaos resistance to reach", example = "0") Double chaosResistTarget,
            @Schema(description = "Whether attribute requirements are a hard rule", example = "true") Boolean checkAttributes,
            @Schema(description = "Prefixes and suffixes kept after scoring each mod alone", example = "10") Integer shortlistSize) {

        public OptimizeRequest toRequest() {
            ScoreWeights w = weights != null
                    ? new ScoreWeights(weights.dps(), weights.ehp(), weights.pool(), weights.armourEvasion())
                    : ScoreWeights.profile(profile);
            HardRules rules = new HardRules(chaosResistTarget == null ? 0 : chaosResistTarget,
                    checkAttributes == null || checkAttributes);
            return new OptimizeRequest(PobBuild.parse(build), slot, baseType, itemLevel, w, rules,
                    shortlistSize == null ? 0 : shortlistSize);
        }
    }

    public record Weights(double dps, double ehp, double pool, double armourEvasion) {
    }
}
