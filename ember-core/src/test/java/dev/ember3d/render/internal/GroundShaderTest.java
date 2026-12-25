package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.assets.internal.ShaderFiles.Param;
import dev.ember3d.render.QualityTier;
import org.junit.jupiter.api.Test;

/**
 * The ground shader (F3-083), headless. BuiltInShadersTest checks its GLSL for both platforms' headers; compiling
 * needs a GPU: demo-ground does that on desktop and the phone.
 */
class GroundShaderTest {

    private final MaterialLibrary library = new MaterialLibrary(QualityTier.LOW_POLY, false);

    @Test
    void theGroundShaderIsBuiltInForBothTiersWithToonsBandsAndShadowBrightness() {
        ShaderEntry ground = library.entry("ember.ground");
        ShaderEntry toon = library.entry("ember.toon");

        assertThat(ground.problem).isNull();
        assertThat(ground.file.features()).containsExactlyInAnyOrder("lit", "shadowed", "fog", "instanced");
        assertThat(ground.file.params()).extracting(Param::name)
                .containsExactlyInAnyOrder("bands", "bandSoftness", "shadowBrightness");
        assertThat(toon.file.params()).extracting(Param::name).as("a toon material changes over by its shader ID")
                .contains("bands", "bandSoftness", "shadowBrightness");
        assertThat(new MaterialLibrary(QualityTier.SEMIREALISTIC, false).entry("ember.ground").problem).isNull();
    }

    @Test
    void itTakesOneSampleOfTheShadowMap() {
        String own = library.entry("ember.ground").fragment.text;
        String main = own.substring(own.indexOf("float ember_groundShadow()"));

        String one = own.substring(own.indexOf("float ember_shadowOne()"), own.indexOf("#elif defined(emberCascadesFlag)"));

        assertThat(main).containsOnlyOnce("ember_shadowOne(").doesNotContain("getShadow()");
        assertThat(one).containsOnlyOnce("ember_shadowSample(");
    }
}
