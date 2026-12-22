package dev.ember3d.particles.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import dev.ember3d.particles.EffectPreview;
import org.junit.jupiter.api.Test;

/** What tools do with effects while they are made (F3-122). */
class PreviewTest {

    private static final String SMALL = """
            { "version": 2, "emitters": [ { "name": "a", "loop": true, "rate": 20, "max": 20, "lifetime": 1,
              "speed": 1 } ] }""";

    private final TestEffects fx = new TestEffects();
    private final EffectPreview preview = fx.pool.preview();

    @Test
    void whatPlaysGoesOnWithTheNewContent() {
        preview.show("effect.new", false, TestEffects.parse(SMALL));
        int handle = fx.pool.play("effect.new", 0f, 0f, 0f);
        assertThat(handle).as("without an asset").isPositive();
        fx.run(60);
        int before = fx.pool.effectParticles();
        assertThat(before).isBetween(15, 20);
        preview.show("effect.new", false, TestEffects.parse(SMALL.replace("20", "400")));
        fx.run(30);
        assertThat(fx.pool.isPlaying(handle)).as("not started again").isTrue();
        assertThat(fx.pool.effectParticles()).as("more than its arrays held").isGreaterThan(150);
        preview.show("effect.new", false, null);
        fx.run(1);
        assertThat(fx.pool.isPlaying(handle)).isFalse();
    }

    @Test
    void contentWithMistakesChangesNothing() {
        preview.show("effect.new", false, TestEffects.parse(SMALL));
        int handle = fx.pool.play("effect.new", 0f, 0f, 0f);
        assertThatThrownBy(() -> preview.show("effect.new", false, TestEffects.parse(SMALL.replace("speed", "sped"))))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("sped");
        fx.run(10);
        assertThat(fx.pool.isPlaying(handle)).isTrue();
        preview.show("trail.new", true, TestEffects.parse("{ \"version\": 1, \"width\": 2 }"));
        assertThat(fx.pool.beam("trail.new", new com.badlogic.gdx.math.Vector3(),
                new com.badlogic.gdx.math.Vector3(1f, 0f, 0f), 1f)).isPositive();
    }

    @Test
    void itStandsAndGoesOnByHand() {
        preview.show("effect.new", false, TestEffects.parse(SMALL));
        fx.pool.play("effect.new", 0f, 0f, 0f);
        preview.pace(0f);
        fx.run(60);
        assertThat(fx.pool.effectParticles()).isZero();
        for (int i = 0; i < 30; i++) {
            preview.advance(1f / 60f);
        }
        int n = fx.pool.effectParticles();
        assertThat(n).isBetween(8, 11);
        fx.run(60);
        assertThat(fx.pool.effectParticles()).isEqualTo(n);
        PerspectiveCamera camera = new PerspectiveCamera(60f, 100f, 100f);
        camera.position.set(0f, 0f, 5f);
        camera.lookAt(0f, 0f, 0f);
        camera.update();
        float[] corners = new float[100 * 12];
        assertThat(preview.corners(corners, camera)).isEqualTo(n);
        assertThat(Math.abs(corners[0] - corners[6])).as("one stands across").isGreaterThan(0.01f);
        EffectPreview.Cost cost = preview.cost();
        assertThat(cost.particles()).isEqualTo(n);
        assertThat(cost.draws()).isEqualTo(1);
        assertThat(cost.millis()).isGreaterThan(0f);
        assertThat(cost.trails()).isCloseTo(0, within(0));
    }
}
