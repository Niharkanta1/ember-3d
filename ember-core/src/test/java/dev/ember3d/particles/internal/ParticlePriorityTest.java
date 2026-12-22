package dev.ember3d.particles.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import org.junit.jupiter.api.Test;

/** What happens when there are too many particles, and far away (F3-120). */
class ParticlePriorityTest {

    private final TestEffects fx = new TestEffects();

    private void effect(String id, int priority, int count, String more) {
        fx.whole(id, "{ \"version\": 2, \"priority\": " + priority + more + ", \"emitters\": [ { \"bursts\": [[0, "
                + count + "]], \"lifetime\": 100 } ] }");
    }

    @Test
    void theLeastImportantEndsFirst() {
        fx.pool.playing().limits(100, 1f, 0);
        effect("effect.dust", 0, 60, "");
        effect("effect.blast", 5, 80, "");
        int dust = fx.pool.play("effect.dust", 0f, 0f, 0f);
        fx.run(1);
        int blast = fx.pool.play("effect.blast", 0f, 0f, 0f);
        fx.run(1);
        assertThat(fx.pool.isPlaying(dust)).isFalse();
        assertThat(fx.cloud(blast, 0).count).isEqualTo(80);
        int again = fx.pool.play("effect.dust", 0f, 0f, 0f);
        fx.run(1);
        assertThat(fx.cloud(again, 0).count).as("what is left").isEqualTo(20);
        assertThat(fx.pool.playing().dropped()).isPositive();
        assertThat(fx.pool.isPlaying(blast)).isTrue();
    }

    @Test
    void weakerDevicesMakeAShareButNeverNone() {
        fx.pool.playing().limits(1000, 0.4f, 0);
        effect("effect.a", 0, 50, "");
        effect("effect.b", 0, 1, "");
        int a = fx.pool.play("effect.a", 0f, 0f, 0f);
        int b = fx.pool.play("effect.b", 0f, 0f, 0f);
        fx.run(1);
        assertThat(fx.cloud(a, 0).count).isEqualTo(20);
        assertThat(fx.cloud(b, 0).count).isEqualTo(1);
    }

    @Test
    void farEffectsAreNotStartedAndLoopsWait() {
        PerspectiveCamera camera = new PerspectiveCamera(60f, 100f, 100f);
        fx.pool.playing().look(camera);
        effect("effect.near", 0, 5, ", \"maxDistance\": 10");
        assertThat(fx.pool.play("effect.near", 0f, 0f, 20f)).isZero();
        assertThat(fx.pool.play("effect.near", 0f, 0f, 5f)).isPositive();
        fx.whole("effect.fire", "{ \"version\": 2, \"maxDistance\": 10, \"emitters\": [ { \"loop\": true, "
                + "\"rate\": 60, \"lifetime\": 0.2 } ] }");
        int fire = fx.pool.play("effect.fire", 0f, 0f, 20f);
        fx.run(60);
        assertThat(fire).isPositive();
        assertThat(fx.cloud(fire, 0)).isNull();
        camera.position.set(0f, 0f, 15f);
        fx.pool.playing().look(camera);
        fx.run(60);
        assertThat(fx.cloud(fire, 0).count).isGreaterThan(8);
    }
}
