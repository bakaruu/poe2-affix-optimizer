package dev.bakaru.affixoptimizer.pob;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PobBuildCodesTest {

    private static final String XML = "<?xml version=\"1.0\"?><PathOfBuilding2><Build level=\"90\"/></PathOfBuilding2>";

    @Test
    void decodesWhatItEncodes() {
        String code = PobBuildCodes.encode(XML);
        assertThat(code).doesNotContain("+", "/");
        assertThat(PobBuildCodes.toXml(code)).isEqualTo(XML);
    }

    @Test
    void acceptsCodesWithStandardBase64AndLineBreaks() {
        String code = PobBuildCodes.encode(XML).replace('-', '+').replace('_', '/');
        String wrapped = code.substring(0, 10) + "\n" + code.substring(10);
        assertThat(PobBuildCodes.toXml(wrapped)).isEqualTo(XML);
    }

    @Test
    void passesXmlThrough() {
        assertThat(PobBuildCodes.toXml("  " + XML + "\n")).isEqualTo(XML);
    }

    @Test
    void rejectsGarbage() {
        assertThatThrownBy(() -> PobBuildCodes.toXml("not a build!")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PobBuildCodes.toXml("aGVsbG8gd29ybGQ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PobBuildCodes.toXml(" ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void sameXmlSameBuildId() {
        assertThat(PobBuild.parse(XML).id()).isEqualTo(PobBuild.parse(PobBuildCodes.encode(XML)).id());
    }
}
