package dev.ember3d.audio;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.Camera;
import dev.ember3d.audio.internal.GdxAudio;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.testing.Garbage;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Positional one-shots, loops, emitters and the camera listener allocate nothing per frame (F3-032, criterion 9).
 * Desktop JVM only (test code).
 */
class AudioAllocationTest {

    static Camera camera() {
        return new Camera() {   // no matrices needed (they would need the natives)
            @Override
            public void update() {
            }

            @Override
            public void update(boolean updateFrustum) {
            }
        };
    }

    @Test
    void aThousandFramesOfPositionalSoundDoNotAllocate() {
        QuietSound fire = new QuietSound();
        QuietSound shot = new QuietSound();
        GdxAudio audio = QuietSound.audio(Map.of("sfx.fire", fire, "sfx.shot", shot));
        audio.setLimit("sfx.shot", 4);
        audio.setDistances("sfx.fire", 2f, 16f);
        Camera camera = camera();
        camera.position.set(0f, 12f, -8f);
        camera.lookAt(0f, 0f, 0f);
        World world = new World(false);
        TimeState time = new TimeState(1f / 60f);
        world.addSystem(new SoundEmitterSystem(world, audio));
        int[] emitters = new int[16];
        for (int i = 0; i < emitters.length; i++) {
            emitters[i] = world.create();
            world.add(emitters[i], new Transform()).teleport(i - 8f, 0f, i % 4);
            world.add(emitters[i], new SoundEmitter()).sound = "sfx.fire";
        }
        long free = audio.loopAt("sfx.fire", 3f, 0f, 3f, 1f, 1f);

        Runnable frame = new Runnable() {
            int n;

            @Override
            public void run() {
                n++;
                camera.position.x = (n % 100) * 0.1f;
                audio.setCamera(camera);
                audio.update(1f / 60f);
                audio.playAt("sfx.shot", n % 13 - 6f, 0f, n % 5);
                audio.setSoundPosition(free, 3f, 0f, n % 7);
                world.get(emitters[n % emitters.length], Transform.class).position.x += 0.01f;
                world.runPhase(Phase.UPDATE, time);
            }
        };
        for (int i = 0; i < 600; i++) {
            frame.run();
        }
        long allocated = Garbage.fewest(4, 1_000, frame);
        assertThat(fire.loopsRunning()).isEqualTo(17);
        assertThat(shot.plays).isEqualTo(4_600);
        assertThat(allocated).as("bytes allocated over 1,000 frames").isZero();
    }
}
