package dev.ember3d.render;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.Color;
import org.junit.jupiter.api.Test;

/** The scene-wide light settings (F3-013): defaults, reset, validation and clamping. */
class LightingTest {

    @Test
    void startsWithTheDefaultsAndResetRestoresThem() {
        Lighting l = new Lighting();
        assertThat(l.problem()).isNull();
        assertThat(l.shadows).isTrue();
        assertThat(l.defaultSun).isTrue();
        assertThat(l.fog).isFalse();
        assertThat(l.shadowMapSize).as("0: the graphics level's size").isZero();
        assertThat(l.shadowDistance).as("0: the graphics level's distance").isZero();
        assertThat(l.fogColor.a).as("alpha 0: the clear colour").isZero();

        l.ambientColor.set(Color.RED);
        l.ambientIntensity = 2f;
        l.shadows = false;
        l.fog = true;
        l.fogStart = 1f;
        l.shadowMapSize = 512;
        assertThat(l.reset()).isSameAs(l);

        assertThat(l.ambientColor).isEqualTo(Color.WHITE);
        assertThat(l.ambientIntensity).isEqualTo(0.45f);
        assertThat(l.shadows).isTrue();
        assertThat(l.fog).isFalse();
        assertThat(l.fogStart).isEqualTo(20f);
        assertThat(l.shadowMapSize).isZero();
    }

    @Test
    void theSunsMapsAndTheNumberOfLightsAreCheckedToo() {
        Lighting l = new Lighting();
        assertThat(l.cascades).as("0: the graphics level's number").isZero();
        l.cascades = 5;
        assertThat(l.problem()).isEqualTo("Lighting.cascades must be 0 (the graphics level's number) to 4, got 5");
        l.clamp();
        assertThat(l.cascades).isEqualTo(4);
        l.mostLights = 300;
        assertThat(l.problem()).isEqualTo("Lighting.mostLights must be from 0 to 256, got 300");
        l.clamp();
        assertThat(l.mostLights).isEqualTo(256);
        l.cascadeSplit = Float.NaN;
        assertThat(l.problem()).isEqualTo("Lighting.cascadeSplit must be from 0 to 1, got NaN");
        l.clamp();
        assertThat(l.problem()).isNull();
        l.cascadeSplit = 0f;
        assertThat(l.reset().cascades).isZero();
        assertThat(l.cascadeSplit).isEqualTo(0.7f);
    }

    @Test
    void lowFogAndSoftShadowsAreCheckedToo() {
        Lighting l = new Lighting();
        l.fogLowTop = -3f;
        assertThat(l.problem()).isEqualTo("Lighting.fogLowBottom (-1.0) must be less than fogLowTop (-3.0)");
        l.clamp();
        assertThat(l.fogLowBottom).isEqualTo(-4f);
        l.fogLowAmount = 1.5f;
        assertThat(l.problem()).isEqualTo("Lighting.fogLowAmount must be from 0 to 1, got 1.5");
        l.clamp();
        l.shadowSoftness = 3;
        assertThat(l.problem()).isEqualTo("Lighting.shadowSoftness must be 0, 1 or 2, got 3");
        l.clamp();
        l.shadowStrength = Float.NaN;
        assertThat(l.problem()).isEqualTo("Lighting.shadowStrength must be from 0 to 1, got NaN");
        l.clamp();
        assertThat(l.problem()).isNull();
        assertThat(l.reset().fogLowAmount).isZero();
        assertThat(l.shadowSoftness).isZero();
        assertThat(l.shadowStrength).isEqualTo(1f);
    }

    @Test
    void namesTheFirstInvalidSettingAndClampsIt() {
        Lighting l = new Lighting();
        l.fogStart = 20f;
        l.fogEnd = 10f;
        assertThat(l.problem()).isEqualTo("Lighting.fogEnd (10.0) must be greater than fogStart (20.0)");
        l.clamp();
        assertThat(l.problem()).isNull();
        assertThat(l.fogEnd).isEqualTo(21f);

        l.shadowMapSize = 1000;
        assertThat(l.problem()).isEqualTo("Lighting.shadowMapSize must be 0 (the graphics level's size) or a "
                + "power of two from 256 to 4096, got 1000");
        l.clamp();
        assertThat(l.shadowMapSize).isZero();

        l.shadowDistance = -1f;
        assertThat(l.problem()).isEqualTo("Lighting.shadowDistance must be > 0, or 0 for the graphics level's, "
                + "got -1.0");
        l.ambientIntensity = Float.NaN;
        assertThat(l.problem()).isEqualTo("Lighting.ambientIntensity must be >= 0, got NaN");
        l.clamp();
        assertThat(l.problem()).isNull();

        l.shadowMapSize = 4096;
        assertThat(l.problem()).isNull();
    }
}
