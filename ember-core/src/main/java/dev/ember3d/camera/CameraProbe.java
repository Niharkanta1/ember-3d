package dev.ember3d.camera;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * Tells a camera rig how much room there is (F3-066), so that rigs need no physics: {@code PhysicsCameraProbe} in
 * {@code kit-physics} asks {@code ember-physics}, {@link PlanarCameraProbe} the planar collision of the core. Called
 * every frame; it must not allocate.
 */
@PublicApi
public interface CameraProbe {

    /**
     * Metres that the centre of a ball can move from a point without touching anything, at most {@code distance}.
     *
     * @param direction of length 1
     * @param mask      the layers that stop the camera
     * @param ignore    an entity that does not, usually the one the camera follows; or {@code World.NONE}
     */
    float free(Vector3 from, Vector3 direction, float distance, float radius, int mask, int ignore);

    /**
     * Metres along a thin ray to the first thing it meets, or {@code distance} when there is none (F3-161): what the
     * cross on the screen points at. A probe with rays of its own is more exact than this, which moves a small ball.
     */
    default float ray(Vector3 from, Vector3 direction, float distance, int mask, int ignore) {
        return free(from, direction, distance, 0.01f, mask, ignore);
    }
}
