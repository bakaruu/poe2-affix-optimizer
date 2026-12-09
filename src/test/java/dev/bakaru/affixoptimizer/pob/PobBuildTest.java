package dev.bakaru.affixoptimizer.pob;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PobBuildTest {

    @Test
    void setsTheMainSkillGroup() {
        PobBuild build = PobBuild.ofXml("<PathOfBuilding2><Build level=\"90\" mainSocketGroup=\"1\"/>"
                + "<Skills><Skill mainSocketGroup=\"1\"/></Skills></PathOfBuilding2>");

        PobBuild other = build.withMainSocketGroup(10);

        assertThat(other.xml()).contains("<Build level=\"90\" mainSocketGroup=\"10\"/>")
                // only the <Build> element changes
                .contains("<Skill mainSocketGroup=\"1\"/>");
        assertThat(other.id()).isNotEqualTo(build.id());
        assertThat(build.withMainSocketGroup((Integer) null)).isSameAs(build);
    }

    @Test
    void addsTheAttributeWhenMissing() {
        PobBuild build = PobBuild.ofXml("<PathOfBuilding2><Build level=\"90\"></Build></PathOfBuilding2>");
        assertThat(build.withMainSocketGroup(3).xml()).contains("<Build mainSocketGroup=\"3\" level=\"90\">");
        assertThat(PobBuild.ofXml("<PathOfBuilding2/>").xml()).isNotNull();
        assertThatThrownBy(() -> PobBuild.ofXml("<PathOfBuilding2/>").withMainSocketGroup(2))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> build.withMainSocketGroup(0)).isInstanceOf(IllegalArgumentException.class);
    }
}
