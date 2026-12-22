package dev.ember3d.particles.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.particles.EffectSource;
import dev.ember3d.particles.EffectSourceSystem;
import dev.ember3d.particles.ParticleEffect;
import dev.ember3d.render.internal.BillboardSource;
import org.junit.jupiter.api.Test;

/** Playing, moving and stopping effects (F3-120). */
class EffectHandleTest {

    private final TestEffects fx = new TestEffects();

    private static final String FIRE = "{ \"loop\": true, \"rate\": 60, \"lifetime\": 0.5, \"speed\": 0, "
            + "\"shape\": \"point\" }";

    @Test
    void aLoopGoesOnUntilItIsStopped() {
        fx.file("effect.fire", FIRE);
        int h = fx.pool.play("effect.fire", 0f, 0f, 0f);
        assertThat(h).isPositive();
        fx.run(300);
        assertThat(fx.cloud(h, 0).count).isBetween(28, 32);
        fx.pool.stop(h);
        fx.run(10);
        assertThat(fx.pool.isPlaying(h)).as("the last ones burn out").isTrue();
        fx.run(40);
        assertThat(fx.pool.isPlaying(h)).isFalse();
        int next = fx.pool.play("effect.fire", 0f, 0f, 0f);
        assertThat(next).isNotEqualTo(h);
        fx.pool.remove(h);
        assertThat(fx.pool.isPlaying(next)).as("an old handle is nobody's").isTrue();
        fx.pool.remove(next);
        assertThat(fx.pool.effects()).isZero();
    }

    @Test
    void anUnknownEffectGivesNoHandle() {
        assertThat(fx.pool.play("effect.nothing", 0f, 0f, 0f)).isZero();
        fx.pool.stop(0);
        fx.pool.move(-5, 1f, 2f, 3f);
        assertThat(fx.pool.isPlaying(0)).isFalse();
    }

    @Test
    void aMovedSourceLeavesAnEvenTrack() {
        fx.file("effect.dust", "{ \"loop\": true, \"perMetre\": 10, \"lifetime\": 100, \"speed\": 0 }");
        int h = fx.pool.play("effect.dust", 0f, 0f, 0f);
        for (int i = 1; i <= 4; i++) {
            fx.pool.move(h, i * 2f, 0f, 0f);
            fx.run(1);
        }
        Cloud c = fx.cloud(h, 0);
        assertThat(c.count).isBetween(79, 80);
        int first = 0;
        for (int i = 0; i < c.count; i++) {
            first += c.position[i * 3] < 4f ? 1 : 0;
        }
        assertThat(first).isBetween(38, 42);
    }

    @Test
    void oldEffectsAndBurstsWorkWithBoth() {
        fx.pool.define("sparks", new ParticleEffect().setLifetime(1f, 1f));
        int h = fx.pool.play("sparks", 0f, 0f, 0f);
        fx.run(1);
        assertThat(fx.cloud(h, 0).count).isEqualTo(new ParticleEffect().count);
        assertThat(fx.pool.count()).as("the others are not touched").isZero();
        fx.file("effect.fire", FIRE);
        fx.pool.burst("effect.fire", 0f, 0f, 0f, 0f, 1f, 0f);
        assertThat(fx.pool.effects()).isEqualTo(2);
        fx.run(200);
        assertThat(fx.pool.effects()).as("a burst does not loop").isZero();
    }

    @Test
    void aSourceFollowsItsEntityAndEndsWithIt() {
        fx.file("effect.fire", FIRE);
        World world = fx.world;
        world.addSystem(new EffectSourceSystem(world, fx.pool));
        int e = world.create();
        world.add(e, new Transform()).position.set(1f, 0f, 0f);
        EffectSource s = world.add(e, new EffectSource());
        s.effect = "effect.fire";
        s.offset.set(0f, 2f, 0f);
        TimeState time = new TimeState(1f / 60f);
        Runnable frame = () -> {
            world.runPhase(Phase.FIXED, time);   // keeps where things were
            world.runPhase(Phase.RENDER, time);
            fx.run(1);
        };
        for (int i = 0; i < 30; i++) {
            frame.run();
        }
        assertThat(fx.pool.effects()).isEqualTo(1);
        PerspectiveCamera camera = new PerspectiveCamera(60f, 100f, 100f);
        camera.position.set(1f, 2f, 5f);
        camera.lookAt(1f, 2f, 0f);
        camera.update();
        EffectPool playing = fx.pool.playing();
        float[] out = new float[playing.capacity() * 4 * BillboardSource.VERTEX_FLOATS];
        playing.look(camera);
        int n = playing.write(out, camera);
        assertThat(n).isGreaterThan(20).isEqualTo(playing.groupCount(0));
        assertThat(new Vector3(out[0], out[1], out[2]).dst(1f, 2f, 0f)).isLessThan(0.3f);
        camera.lookAt(1f, 2f, 50f);
        camera.update();
        assertThat(playing.write(out, camera)).as("behind the camera").isZero();
        s.playing = false;
        for (int i = 0; i < 40; i++) {
            frame.run();
        }
        assertThat(fx.pool.effects()).isZero();
        s.playing = true;
        frame.run();
        assertThat(fx.pool.effects()).isEqualTo(1);
        world.destroy(e);
        for (int i = 0; i < 40; i++) {
            frame.run();
        }
        assertThat(fx.pool.effects()).isZero();
    }

    @Test
    void effectsWaitUnderAnotherSceneAndEndWithTheirOwn() {
        fx.file("effect.fire", FIRE);
        World under = fx.world;
        int h = fx.pool.play("effect.fire", 0f, 0f, 0f);
        fx.run(20);
        fx.world = new World(false);
        fx.living.add(fx.world);
        fx.run(100);
        assertThat(fx.cloud(h, 0).count).as("held").isBetween(18, 21);
        fx.living.remove(under);
        fx.run(1);
        assertThat(fx.pool.isPlaying(h)).isFalse();
    }

    @Test
    void aChangedFileIsSeenWhilePlaying() {
        fx.file("effect.fire", FIRE);
        int h = fx.pool.play("effect.fire", 0f, 0f, 0f);
        fx.run(5);
        fx.file("effect.fire", FIRE.replace("\"speed\": 0", "\"speed\": 9"));
        fx.run(5);
        Cloud c = fx.cloud(h, 0);
        assertThat(TestEffects.speed(c, c.count - 1).len()).isGreaterThan(8f);
        fx.file("effect.fire", FIRE + ", " + FIRE);
        fx.run(5);
        assertThat(fx.pool.effects()).as("again, with both emitters").isEqualTo(1);
        assertThat(fx.pool.isPlaying(h)).as("for whoever carries it").isTrue();
        assertThat(fx.cloud(h, 1).count).isPositive();
    }
}
