package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.GdxNativesLoader;
import org.junit.jupiter.api.Test;

/** The darkened ground (F3-147), without drawing: easing and turning it on and off. */
class ShadePictureTest {

    static {
        GdxNativesLoader.load();
    }

    private final ShadePicture shade = new ShadePicture();

    @Test
    void itEasesTowardsTheCells() {
        shade.set(-4f, 2f, 8, 4, 2f);
        assertThat(shade.shown(5)).isEqualTo(255);
        assertThat(shade.sizeX()).isEqualTo(16f);
        shade.setFadeSeconds(1f);
        shade.cells().put(5, (byte) 100);
        shade.advance(0.5f);
        assertThat(shade.shown(5)).as("not told yet").isEqualTo(255);
        shade.changed();
        shade.advance(0.3f);
        assertThat(shade.shown(5)).isBetween(176, 181);
        shade.advance(0.01f);
        assertThat(shade.shown(5)).as("waits for more to do").isBetween(176, 181);
        for (int i = 0; i < 60; i++) {
            shade.advance(1f / 60f);
        }
        assertThat(shade.shown(5)).isEqualTo(100);
        assertThat(shade.shown(4)).isEqualTo(255);
        shade.cells().put(5, (byte) 0);
        shade.finish();
        assertThat(shade.shown(5)).isZero();
    }

    @Test
    void itIsOffUntilSetAndAfterClear() {
        assertThat(shade.active()).isFalse();
        assertThatThrownBy(shade::cells).isInstanceOf(IllegalStateException.class);
        shade.set(0f, 0f, 4, 4, 1f);
        assertThat(shade.active()).isTrue();
        shade.clear();
        assertThat(shade.active()).isFalse();
        assertThatThrownBy(() -> shade.set(0f, 0f, 0, 4, 1f)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aSceneThatSetsItOnEnteringKeepsItWhenItsWorldIsDrawnFirst() {
        shade.set(0f, 0f, 4, 4, 1f);
        shade.worldChanged();
        assertThat(shade.active()).as("set since the last frame").isTrue();
        shade.advance(0.016f);
        shade.worldChanged();
        assertThat(shade.active()).as("of the world before").isFalse();
    }
}
