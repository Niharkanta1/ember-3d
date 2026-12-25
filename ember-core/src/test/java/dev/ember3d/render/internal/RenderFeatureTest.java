package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import dev.ember3d.core.LogConfig;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.GraphicsSettings;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.RenderFeature;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Which parts of a dark mood are drawn (F3-167): what the game asks for, the level leaves on and the device can. */
class RenderFeatureTest {

    private static final Set<RenderFeature> ALL = EnumSet.allOf(RenderFeature.class);

    private GdxRenderer renderer;

    @BeforeEach
    void install() {
        HeadlessGdx.install();
        renderer = renderer(QualityTier.LOW_POLY);
    }

    @AfterEach
    void clear() {
        HeadlessGdx.clear();
        LogConfig.resetToDefaults();
    }

    private static GdxRenderer renderer(QualityTier tier) {
        return new GdxRenderer(tier, Color.BLACK, HeadlessGdx.stub(Batch.class));
    }

    private Set<RenderFeature> drawn() {
        Set<RenderFeature> out = EnumSet.noneOf(RenderFeature.class);
        for (RenderFeature f : ALL) {
            if (renderer.has(f)) {
                out.add(f);
            }
        }
        return out;
    }

    @Test
    void lowPolyDrawsNoneUnlessAGameAsks() {
        assertThat(drawn()).isEmpty();
        renderer.setFeatures(Set.of(RenderFeature.LIT_FOG, RenderFeature.SKY_LIGHT));
        assertThat(drawn()).containsExactly(RenderFeature.LIT_FOG, RenderFeature.SKY_LIGHT);
    }

    @Test
    void eachIsTurnedOffAndOnByItself() {
        renderer.setFeatures(ALL);
        assertThat(drawn()).isEqualTo(ALL);
        for (RenderFeature f : ALL) {
            renderer.graphics().features.remove(f);
            renderer.setGraphicsLevel(renderer.graphicsLevel());
            assertThat(drawn()).isEqualTo(EnumSet.complementOf(EnumSet.of(f)));
            renderer.graphics().features.add(f);
            renderer.setGraphicsLevel(renderer.graphicsLevel());
            assertThat(drawn()).isEqualTo(ALL);
        }
    }

    @Test
    void theLowestLevelKeepsOnlyWhatCostsLeast() {
        renderer.setFeatures(ALL);
        renderer.setGraphicsLevel(GraphicsLevel.LOW);
        assertThat(drawn()).containsExactly(RenderFeature.TONE_MAPPING, RenderFeature.COLOR_TABLE,
                RenderFeature.DARK_CORNERS);
        renderer.setGraphicsLevel(GraphicsLevel.MEDIUM);
        assertThat(drawn()).isEqualTo(ALL);
    }

    @Test
    void aDeviceThatCannotGoesWithout() {
        renderer.unable(RenderFeature.BRIGHT_TARGET);
        renderer.setFeatures(ALL);
        assertThat(drawn()).isEqualTo(EnumSet.complementOf(EnumSet.of(RenderFeature.BRIGHT_TARGET)));
    }

    @Test
    void numbersOfZeroTurnThemOffToo() {
        renderer.setFeatures(ALL);
        GraphicsSettings s = renderer.graphics();
        s.litFog = 0;
        s.mostLights = 0;
        s.spotShadows = 0;
        renderer.setGraphicsLevel(renderer.graphicsLevel());
        assertThat(drawn()).isEqualTo(EnumSet.complementOf(EnumSet.of(RenderFeature.LIT_FOG, RenderFeature.MANY_LIGHTS,
                RenderFeature.LAMP_SHADOWS)));
        s.mostLights = 200;
        s.spotShadows = 8;
        renderer.setGraphicsLevel(renderer.graphicsLevel());
        assertThat(s.mostLights).isEqualTo(32);
        assertThat(s.spotShadows).isEqualTo(1);
    }

    @Test
    void semirealisticHasAllWithoutBeingAsked() {
        renderer = renderer(QualityTier.SEMIREALISTIC);
        assertThat(renderer.has(RenderFeature.LIT_FOG)).isTrue();
        assertThat(renderer.has(RenderFeature.DARK_CORNERS)).isTrue();
    }
}
