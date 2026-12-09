package dev.bakaru.affixoptimizer.api;

import dev.bakaru.affixoptimizer.advisor.AdviceRequest;
import dev.bakaru.affixoptimizer.optimizer.HardRules;
import dev.bakaru.affixoptimizer.optimizer.OptimizeRequest;
import dev.bakaru.affixoptimizer.optimizer.ScoreWeights;
import dev.bakaru.affixoptimizer.pob.PobBuild;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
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
            @NotBlank String build,
            @Schema(description = MAIN_SKILL_DOC, example = "10") @Min(1) Integer mainSkillGroup) {

        public PobBuild toBuild() {
            return PobBuild.parse(build).withMainSocketGroup(mainSkillGroup);
        }
    }

    static final String MAIN_SKILL_DOC = "Skill group to calculate damage for (PoB's 1-based number, see 'skills' in "
            + "/api/pob/stats). Leave out to use the main skill saved in the build.";

    public record EvaluateRequest(
            @Schema(description = "PoB build code or build XML") @NotBlank String build,
            @Schema(description = "PoB slot name", example = "Ring 1") @NotBlank String slot,
            @Schema(description = "Item text (Ctrl+C in game, or PoB's item text). Leave out for an empty slot.",
                    example = "Rarity: Rare\nTest Ring\nGold Ring\n+80 to maximum Life\n+40% to Cold Resistance")
            String item,
            @Schema(description = MAIN_SKILL_DOC) @Min(1) Integer mainSkillGroup) {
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
            @Schema(description = "Prefixes and suffixes kept after scoring each mod alone", example = "10") Integer shortlistSize,
            @Schema(description = MAIN_SKILL_DOC) @Min(1) Integer mainSkillGroup) {

        public OptimizeRequest toRequest() {
            ScoreWeights w = weights != null
                    ? new ScoreWeights(weights.dps(), weights.ehp(), weights.pool(), weights.armourEvasion())
                    : ScoreWeights.profile(profile);
            HardRules rules = new HardRules(chaosResistTarget == null ? 0 : chaosResistTarget,
                    checkAttributes == null || checkAttributes);
            return new OptimizeRequest(PobBuild.parse(build).withMainSocketGroup(mainSkillGroup), slot, baseType, itemLevel, w, rules,
                    shortlistSize == null ? 0 : shortlistSize);
        }
    }

    public record AdviseBody(
            @Schema(description = "PoB build code or build XML") @NotBlank String build,
            @Schema(description = MAIN_SKILL_DOC, example = "10") @Min(1) Integer mainSkillGroup,
            @Schema(description = "glass_cannon, balanced or tanky; ignored when weights are given", example = "balanced")
            String profile,
            @Schema(description = "Your own score weights instead of a profile") Weights weights,
            @Schema(description = "Chaos resistance to reach", example = "0") Double chaosResistTarget,
            @Schema(description = "Whether attribute requirements are a hard rule", example = "true") Boolean checkAttributes,
            @Schema(description = "Most effective HP a change may cost, as a fraction (0.03 = 3%)", example = "0.03")
            @DecimalMin("0") @DecimalMax("1") Double maxEhpLoss,
            @Schema(description = "How many passive points away to look", example = "5") @Min(1) @Max(10) Integer maxDistance,
            @Schema(description = "Skill group whose supports to check; leave out for the main skill") @Min(1) Integer supportGroup,
            @Schema(description = "Upgrades kept in each list", example = "15") @Min(1) @Max(100) Integer limit) {

        public AdviceRequest toRequest() {
            ScoreWeights w = weights != null
                    ? new ScoreWeights(weights.dps(), weights.ehp(), weights.pool(), weights.armourEvasion())
                    : ScoreWeights.profile(profile);
            HardRules rules = new HardRules(chaosResistTarget == null ? 0 : chaosResistTarget,
                    checkAttributes == null || checkAttributes);
            return new AdviceRequest(PobBuild.parse(build).withMainSocketGroup(mainSkillGroup), w, rules,
                    maxEhpLoss == null ? AdviceRequest.DEFAULT_MAX_EHP_LOSS : maxEhpLoss,
                    maxDistance == null ? 0 : maxDistance, supportGroup, limit == null ? 0 : limit);
        }
    }

    public record Weights(double dps, double ehp, double pool, double armourEvasion) {
    }
}
