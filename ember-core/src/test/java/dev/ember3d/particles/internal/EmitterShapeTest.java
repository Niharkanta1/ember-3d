package dev.ember3d.particles.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.Test;

/** Where particles begin and which way they fly (F3-120). */
class EmitterShapeTest {

    private final TestEffects fx = new TestEffects();

    private interface Check {
        void of(Vector3 at, Vector3 speed);
    }

    private void each(String shape, Vector3 direction, Check check) {
        fx.file("effect.shape", "{ \"bursts\": [[0, 300]], \"lifetime\": 9, \"speed\": 1, \"shape\": " + shape + " }");
        int h = fx.pool.play("effect.shape", new Vector3(), direction);
        fx.pool.playing().update(1e-5f);
        Cloud c = fx.cloud(h, 0);
        assertThat(c.count).isEqualTo(300);
        for (int i = 0; i < c.count; i++) {
            check.of(TestEffects.at(c, i), TestEffects.speed(c, i));
        }
    }

    @Test
    void shapesHoldTheirParticles() {
        each("\"point\"", null, (at, v) -> {
            assertThat(at.len()).isLessThan(1e-3f);
            assertThat(v.len()).isCloseTo(1f, within(1e-3f));
        });
        each("{ \"type\": \"ball\", \"radius\": 2 }", null, (at, v) -> assertThat(at.len()).isLessThan(2.01f));
        each("{ \"type\": \"halfBall\", \"radius\": 2, \"from\": \"edge\" }", null, (at, v) -> {
            assertThat(at.len()).isCloseTo(2f, within(1e-2f));
            assertThat(at.y).isGreaterThan(-0.01f);
            assertThat(at.cpy().nor().dot(v)).as("outwards").isCloseTo(1f, within(1e-2f));
        });
        each("{ \"type\": \"cone\", \"radius\": 0.5, \"angle\": 30 }", null, (at, v) -> {
            assertThat(at.y).isCloseTo(0f, within(1e-3f));
            assertThat(at.len()).isLessThan(0.51f);
            assertThat(v.y).isGreaterThan(0.86f);
        });
        each("{ \"type\": \"box\", \"size\": [2, 4, 6], \"from\": \"edge\" }", null, (at, v) -> assertThat(
                Math.max(Math.abs(at.x), Math.max(Math.abs(at.y) / 2f, Math.abs(at.z) / 3f)))
                .isCloseTo(1f, within(1e-3f)));
        each("{ \"type\": \"ring\", \"radius\": 3, \"width\": 0.5 }", null, (at, v) -> {
            assertThat(at.len()).isBetween(2.74f, 3.26f);
            assertThat(at.y).isCloseTo(0f, within(1e-3f));
        });
        each("{ \"type\": \"line\", \"length\": 4 }", null, (at, v) -> {
            assertThat(Math.abs(at.x)).isLessThan(2.01f);
            assertThat(at.z).isCloseTo(0f, within(1e-3f));
        });
    }

    @Test
    void theDirectionTurnsTheShape() {
        each("{ \"type\": \"cone\", \"radius\": 0, \"angle\": 10 }", new Vector3(0f, 0f, -3f),
                (at, v) -> assertThat(v.z).isLessThan(-0.98f));
    }

    @Test
    void aSpreadLeavesTheDirectionByNoMoreThanItsAngle() {
        each("{ \"type\": \"line\", \"spread\": 20 }", new Vector3(1f, 0f, 0f),
                (at, v) -> assertThat(v.x).isGreaterThan(0.939f));
    }
}
