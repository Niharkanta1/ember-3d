package dev.ember3d.kit.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.camera.CameraProbe;
import dev.ember3d.core.PublicApi;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.Physics;
import java.util.Objects;

/**
 * Keeps a camera out of the bodies of {@code ember-physics} (F3-066):
 * {@code new FollowCameraSystem(world, camera, time, input, new PhysicsCameraProbe(physics))}. The rig's mask says which
 * layers stop it; give loose things a layer of their own to let the camera go through them.
 */
@PublicApi
public final class PhysicsCameraProbe implements CameraProbe {

    private final Physics physics;
    private final CastHit hit = new CastHit();

    public PhysicsCameraProbe(Physics physics) {
        this.physics = Objects.requireNonNull(physics, "physics");
    }

    @Override
    public float free(Vector3 from, Vector3 direction, float distance, float radius, int mask, int ignore) {
        return physics.sphereCast(from, radius, direction, distance, mask, ignore, hit) ? hit.distance : distance;
    }

    @Override
    public float ray(Vector3 from, Vector3 direction, float distance, int mask, int ignore) {
        return physics.raycast(from, direction, distance, mask, ignore, hit) ? hit.distance : distance;
    }
}
