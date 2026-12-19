package dev.ember3d.kit.physics;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.audio.Audio;
import dev.ember3d.camera.CameraShake;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.particles.Particles;

/**
 * What an explosion shows and sounds like (F3-088), by the game's own particles, sound and camera. {@link #of} covers
 * the usual case; a game may write its own.
 */
@PublicApi
public interface Effects {

    /** Nothing to see or hear: for tests and servers. */
    Effects NONE = new Effects() {
        @Override
        public void burst(String effect, float x, float y, float z) {
        }

        @Override
        public void sound(String sound, float x, float y, float z) {
        }

        @Override
        public void shake(float strength, float x, float y, float z, float radius) {
        }
    };

    /** A particle effect at the place. */
    void burst(String effect, float x, float y, float z);

    /** A positional sound at the place. */
    void sound(String sound, float x, float y, float z);

    /** Shakes the cameras by {@code strength} (0 to 1) next to the place, less further off, nothing at 4 radii. */
    void shake(float strength, float x, float y, float z, float radius);

    /**
     * Bursts through {@code particles}, plays through {@code audio} (either may be null) and adds trauma to every
     * {@link CameraShake} in the world by its distance.
     */
    static Effects of(Particles particles, Audio audio, World world) {
        Family cameras = world.family(CameraShake.class);
        Vector3 at = new Vector3();
        return new Effects() {
            @Override
            public void burst(String effect, float x, float y, float z) {
                if (particles != null) {
                    particles.burst(effect, x, y, z, 0f, 1f, 0f);
                }
            }

            @Override
            public void sound(String sound, float x, float y, float z) {
                if (audio != null) {
                    audio.playAt(sound, x, y, z);
                }
            }

            @Override
            public void shake(float strength, float x, float y, float z, float radius) {
                IntArray list = cameras.entities();
                for (int i = 0; i < list.size; i++) {
                    int camera = list.get(i);
                    float share = 1f;
                    if (world.has(camera, Transform.class)) {
                        world.transforms().getWorldPosition(camera, at);
                        share = 1f - at.dst(x, y, z) / Math.max(1e-3f, radius * 4f);
                    }
                    if (share > 0f) {
                        world.get(camera, CameraShake.class).addTrauma(strength * share);
                    }
                }
            }
        };
    }
}
