package dev.ember3d.audio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.audio.internal.GdxAudio;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Sound emitters (F3-032), criterion 7, at 60 frames a second; the audio is updated before each frame's phases, as
 * the engine does. The listener is at the origin, right = +X.
 */
class SoundEmitterSystemTest {

    final QuietSound fire = new QuietSound();
    final QuietSound hum = new QuietSound();
    final GdxAudio audio = QuietSound.audio(Map.of("sfx.fire", fire, "sfx.hum", hum));
    final World world = new World(false);
    final TimeState time = new TimeState(1f / 60f);
    final GameLoop loop = new GameLoop(() -> 16_666_667L, time, phase -> world.runPhase(phase, time), 5);

    SoundEmitterSystemTest() {
        world.addSystem(new SoundEmitterSystem(world, audio));
    }

    int emitter(float x, float z) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        world.add(e, new SoundEmitter()).sound = "sfx.fire";
        return e;
    }

    void frames(int n) {
        for (int i = 0; i < n; i++) {
            audio.update(1f / 60f);
            loop.frame();
        }
    }

    long instance(int e) {
        return world.get(e, SoundEmitter.class).instance;
    }

    @Test
    void itLoopsAtTheEntityAndFollowsIt() {
        int e = emitter(4f, 0f);
        SoundEmitter s = world.get(e, SoundEmitter.class);
        s.volume = 0.5f;
        frames(1);
        long id = instance(e);
        assertThat(id).isNotEqualTo(-1);
        assertThat(fire.looping[(int) id]).isTrue();
        assertThat(fire.pan[(int) id]).isEqualTo(1f);
        assertThat(fire.volume[(int) id]).isEqualTo(0.5f);

        world.get(e, Transform.class).teleport(-2f, 0f, 0f);
        frames(2);
        assertThat(instance(e)).isEqualTo(id);
        assertThat(fire.pan[(int) id]).isCloseTo(-0.5f, within(1e-6f));
        world.get(e, Transform.class).teleport(0f, 0f, 17f);
        frames(2);
        assertThat(fire.volume[(int) id]).isCloseTo(0.25f, within(1e-6f));
        assertThat(fire.loops).isEqualTo(1);
    }

    @Test
    void itStopsWhenPlayingTurnsFalseAndStartsAgainWhenItTurnsTrue() {
        int e = emitter(0f, 0f);
        frames(1);
        long id = instance(e);
        world.get(e, SoundEmitter.class).playing = false;
        frames(1);
        assertThat(fire.looping[(int) id]).isFalse();
        assertThat(instance(e)).isEqualTo(-1);
        frames(10);
        assertThat(fire.loops).isEqualTo(1);
        world.get(e, SoundEmitter.class).playing = true;
        frames(1);
        assertThat(fire.loopsRunning()).isEqualTo(1);
        assertThat(fire.loops).isEqualTo(2);
    }

    @Test
    void changingTheSoundSwitchesTheLoop() {
        int e = emitter(0f, 0f);
        frames(1);
        long id = instance(e);
        world.get(e, SoundEmitter.class).sound = "sfx.hum";
        frames(1);
        assertThat(fire.looping[(int) id]).isFalse();
        assertThat(hum.loopsRunning()).isEqualTo(1);
        world.get(e, SoundEmitter.class).sound = null;
        frames(1);
        assertThat(hum.loopsRunning()).isZero();
    }

    @Test
    void theLoopStopsWhenTheEntityIsDestroyedOrTheWorldCleared() {
        int a = emitter(0f, 0f);
        int b = emitter(1f, 0f);
        frames(1);
        long idA = instance(a);
        world.destroy(a);
        frames(1);   // its tether runs out at the next update
        assertThat(fire.looping[(int) idA]).isTrue();
        frames(1);
        assertThat(fire.looping[(int) idA]).isFalse();
        assertThat(audio.isLooping(idA)).isFalse();
        assertThat(fire.loopsRunning()).isEqualTo(1);

        long idB = instance(b);
        world.clear();
        frames(2);
        assertThat(fire.looping[(int) idB]).isFalse();
        assertThat(fire.loopsRunning()).isZero();
    }

    @Test
    void aLoopStoppedFromOutsideStartsAgain() {
        int e = emitter(0f, 0f);
        frames(1);
        long id = instance(e);
        audio.stop("sfx.fire");
        frames(1);
        assertThat(instance(e)).isNotEqualTo(id);
        assertThat(fire.loopsRunning()).isEqualTo(1);
        assertThat(audio.isLooping(instance(e))).isTrue();
    }
}
