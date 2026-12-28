package dev.ember3d.audio;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.audio.internal.GdxAudio;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** 32 free loops and 64 emitters cost under 0.05 ms a frame on desktop (F3-032), best of five batches. */
class AudioBenchmarkTest {

    @Test
    @Tag("timing")
    void ninetySixLoopsStayUnderFiftyMicroseconds() {
        QuietSound fire = new QuietSound();
        GdxAudio audio = QuietSound.audio(Map.of("sfx.fire", fire));
        World world = new World(false);
        TimeState time = new TimeState(1f / 60f);
        world.addSystem(new SoundEmitterSystem(world, audio));
        for (int i = 0; i < 64; i++) {
            int e = world.create();
            world.add(e, new Transform()).teleport(i % 8 * 3f - 12f, 0f, i / 8 * 3f - 12f);
            world.add(e, new SoundEmitter()).sound = "sfx.fire";
        }
        for (int i = 0; i < 32; i++) {
            audio.loopAt("sfx.fire", i - 16f, 0f, 5f, 1f, 1f);
        }
        for (int i = 0; i < 500; i++) {
            audio.update(1f / 60f);
            world.runPhase(Phase.UPDATE, time);
        }
        long best = Long.MAX_VALUE;
        for (int batch = 0; batch < 5; batch++) {
            long start = System.nanoTime();
            for (int i = 0; i < 200; i++) {
                audio.update(1f / 60f);
                world.runPhase(Phase.UPDATE, time);
            }
            best = Math.min(best, (System.nanoTime() - start) / 200);
        }
        System.out.printf("96 loops: %.4f ms per frame (best of 5)%n", best / 1e6);
        assertThat(fire.loopsRunning()).isEqualTo(96);
        assertThat(best).as("nanoseconds per frame").isLessThan(50_000L);
    }
}
