package dev.bakaru.affixoptimizer.pob;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PobXmlTest {

    private static final String MINE = """
            <PathOfBuilding2>
            \t<Build level="97" mainSocketGroup="10"/>
            \t<Skills activeSkillSet="1"><SkillSet id="1"><Skill label="mine"/></SkillSet></Skills>
            \t<Tree activeSpec="1"><Spec nodes="1,2"/></Tree>
            \t<TreeView zoomLevel="3"/>
            </PathOfBuilding2>""";
    private static final String THEIRS = """
            <PathOfBuilding2>
            \t<Build level="98" mainSocketGroup="15"/>
            \t<Skills activeSkillSet="1"><SkillSet id="1"><Skill label="theirs"/></SkillSet></Skills>
            \t<Tree activeSpec="1"><Spec nodes="3,4"/></Tree>
            \t<Config activeConfigSet="1"/>
            </PathOfBuilding2>""";

    @Test
    void movesASectionFromOneBuildToAnother() {
        String hybrid = PobXml.withSection(MINE, "Tree", PobXml.section(THEIRS, "Tree"));
        assertThat(hybrid).contains("nodes=\"3,4\"").doesNotContain("nodes=\"1,2\"")
                // Tree must not match TreeView, Skills must not match Skill
                .contains("<TreeView zoomLevel=\"3\"/>").contains("label=\"mine\"");
        assertThat(PobXml.section(MINE, "Skills")).contains("label=\"mine\"");
    }

    @Test
    void addsAndRemovesSections() {
        assertThat(PobXml.section(MINE, "Config")).isNull();
        String withConfig = PobXml.withSection(MINE, "Config", PobXml.section(THEIRS, "Config"));
        assertThat(withConfig).contains("<Config activeConfigSet=\"1\"/>").endsWith("</PathOfBuilding2>");
        assertThat(PobXml.withSection(withConfig, "Config", null)).doesNotContain("<Config");
    }

    @Test
    void readsAndSetsBuildAttributes() {
        assertThat(PobXml.buildAttribute(THEIRS, "level")).isEqualTo("98");
        assertThat(PobXml.buildAttribute(MINE, "className")).isNull();
        String changed = PobXml.withBuildAttribute(MINE, "level", "98");
        assertThat(PobXml.buildAttribute(changed, "level")).isEqualTo("98");
        assertThat(PobXml.buildAttribute(changed, "mainSocketGroup")).isEqualTo("10");
    }
}
