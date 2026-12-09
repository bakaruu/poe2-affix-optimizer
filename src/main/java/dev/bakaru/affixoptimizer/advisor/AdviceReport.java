package dev.bakaru.affixoptimizer.advisor;

import dev.bakaru.affixoptimizer.pob.PassivePoints;
import dev.bakaru.affixoptimizer.pob.SkillGroup;

import java.util.List;
import java.util.Map;

/**
 * Everything the advisor found for a build.
 *
 * @param className        class
 * @param ascendancy       ascendancy
 * @param level            character level
 * @param mainSkill        skill the damage numbers are for
 * @param skills           every skill group, so you can check the main one is right
 * @param points           passive points used and available
 * @param current          the main numbers now (DPS, effective HP, life...)
 * @param top              best changes overall, best first
 * @param passives         best tree changes (nodes to take and respecs), best first
 * @param supports         best support gem swaps, best first
 * @param supportValue     what each support in the main skill gives now (the build without it), in %
 * @param utility          changes that barely move the score but change how the build plays
 * @param notes            things to check before trusting the numbers
 */
public record AdviceReport(String className, String ascendancy, Integer level, String mainSkill,
                           List<SkillGroup> skills, PassivePoints points, Map<String, Double> current,
                           List<Upgrade> top, List<Upgrade> passives, List<Upgrade> supports,
                           List<SupportValue> supportValue, List<Upgrade> utility, List<String> notes) {

    /**
     * @param name    the support
     * @param changes % change of the main numbers when it is taken out (negative = it helps)
     * @param utility what else changes when it is taken out (area, cast speed...)
     */
    public record SupportValue(String name, Map<String, Double> changes, List<String> utility) {
    }
}
