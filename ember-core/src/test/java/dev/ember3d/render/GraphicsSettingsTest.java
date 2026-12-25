package dev.ember3d.render;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** What the graphics levels mean (F3-083). */
class GraphicsSettingsTest {

    @Test
    void everyLevelIsValidAndDrawsNoLessThanTheOneBelow() {
        GraphicsSettings below = null;
        for (GraphicsLevel level : GraphicsLevel.values()) {
            GraphicsSettings s = GraphicsSettings.of(level);
            assertThat(s.clamp()).as(level.name()).isNull();
            if (below != null) {
                assertThat(s.renderScale).isGreaterThan(below.renderScale);
                assertThat(s.shadowMapSize).isGreaterThanOrEqualTo(below.shadowMapSize);
                assertThat(s.shadowDistance).isGreaterThan(below.shadowDistance);
                assertThat(s.grassDensity).isGreaterThan(below.grassDensity);
                assertThat(s.grassFadeEnd).isGreaterThan(below.grassFadeEnd);
                assertThat(s.grassKinds).isGreaterThan(below.grassKinds);
                assertThat(s.ragdolls).isGreaterThanOrEqualTo(below.ragdolls);
                assertThat(s.areasDrawn).isGreaterThan(below.areasDrawn);
            }
            below = s;
        }
    }

    @Test
    void thePresetsAreTheMeasuredOnes() {
        GraphicsSettings low = GraphicsSettings.of(GraphicsLevel.LOW);
        GraphicsSettings medium = GraphicsSettings.of(GraphicsLevel.MEDIUM);
        GraphicsSettings high = GraphicsSettings.of(GraphicsLevel.HIGH);

        assertThat(new float[] {low.renderScale, medium.renderScale, high.renderScale})
                .containsExactly(0.6f, 0.75f, 1f);
        assertThat(new int[] {low.shadowMapSize, medium.shadowMapSize, high.shadowMapSize})
                .containsExactly(1024, 2048, 2048);
        assertThat(new float[] {low.shadowDistance, medium.shadowDistance, high.shadowDistance})
                .containsExactly(25f, 40f, 60f);
        assertThat(medium.instancedShadows || medium.smoothSeeThrough || low.instancedShadows || low.smoothSeeThrough)
                .as("only HIGH pays for tree shadows and blending").isFalse();
        assertThat(medium.unitShadows && high.unitShadows && !low.unitShadows).isTrue();
        assertThat(high.instancedShadows && high.smoothSeeThrough).isTrue();
    }

    @Test
    void valuesOutOfRangeAreClampedAndEachFieldNamed() {
        GraphicsSettings s = GraphicsSettings.of(GraphicsLevel.LOW);
        s.renderScale = 2f;
        s.shadowMapSize = 1500;
        s.shadowDistance = Float.NaN;
        s.grassDensity = -1f;
        s.ragdolls = -2;
        s.areasDrawn = 0;

        assertThat(s.clamp()).isEqualTo("GraphicsSettings.renderScale must be from 0.25 to 1.0, got 2.0; using 1.0. "
                + "GraphicsSettings.shadowMapSize must be a power of two from 256 to 4096, got 1500; using 1024. "
                + "GraphicsSettings.shadowDistance must be from 1.0 to 1000.0, got NaN; using 30.0. "
                + "GraphicsSettings.grassDensity must be from 0.0 to 1.0, got -1.0; using 0.0. "
                + "GraphicsSettings.ragdolls must be 0 or more, got -2; using 0. "
                + "GraphicsSettings.areasDrawn must be 1 or more, got 0; using 1.");
        assertThat(s.clamp()).as("clamped now").isNull();

        s.reset();
        assertThat(s.renderScale).isEqualTo(0.6f);
        assertThat(s.areasDrawn).isEqualTo(3);
    }

    /** F3-159. */
    @Test
    void levelsOfDetailComeAsTheirSizesSayAndWallsHideThings() {
        GraphicsSettings s = GraphicsSettings.of(GraphicsLevel.HIGH);
        assertThat(s.detail).isEqualTo(1f);
        assertThat(s.occlusionQueries).isTrue();

        s.detail = 20f;
        assertThat(s.clamp()).isEqualTo("GraphicsSettings.detail must be from 0.1 to 10.0, got 20.0; using 10.0.");
        assertThat(s.detail).isEqualTo(10f);
    }

    /** F3-158. */
    @Test
    void edgesAreSmoothWhereThePictureIsSemirealistic() {
        for (GraphicsLevel level : GraphicsLevel.values()) {
            GraphicsSettings low = GraphicsSettings.of(level, QualityTier.LOW_POLY);
            assertThat(low.samples == 1 && !low.fxaa).as("LOW_POLY looks as it always did").isTrue();
            assertThat(GraphicsSettings.of(level).motionBlur).as("only a player turns it on").isFalse();
        }
        assertThat(GraphicsSettings.of(GraphicsLevel.LOW).samples).isEqualTo(1);
        assertThat(GraphicsSettings.of(GraphicsLevel.MEDIUM).samples).isEqualTo(2);
        GraphicsSettings high = GraphicsSettings.of(GraphicsLevel.HIGH);
        assertThat(high.samples == 4 && high.fxaa && high.depthOfField).isTrue();

        high.samples = 3;
        assertThat(high.clamp()).contains("GraphicsSettings.samples");
        assertThat(high.samples).isEqualTo(2);
        high.samples = 16;
        assertThat(high.clamp()).contains("GraphicsSettings.samples");
        assertThat(high.samples).isEqualTo(4);
    }
}
