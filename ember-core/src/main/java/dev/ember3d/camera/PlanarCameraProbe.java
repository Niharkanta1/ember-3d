package dev.ember3d.camera;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.RayHit;
import dev.ember3d.core.PublicApi;
import java.util.Objects;

/**
 * Room for a camera among the planar colliders of {@code ember.collision} (F3-066), for games without physics. Looks at
 * the height the ball starts from: what is lower does not stop the camera, and the ground and ceilings never do.
 */
@PublicApi
public final class PlanarCameraProbe implements CameraProbe {

    /** How far behind what is ignored it goes on looking, in metres. */
    private static final float PAST = 0.01f;
    private static final int TRIES = 4;

    private final Collision collision;
    private final RayHit hit = new RayHit();

    public PlanarCameraProbe(Collision collision) {
        this.collision = Objects.requireNonNull(collision, "collision");
    }

    @Override
    public float free(Vector3 from, Vector3 direction, float distance, float radius, int mask, int ignore) {
        float along = (float) Math.sqrt(direction.x * direction.x + direction.z * direction.z);
        if (along < 1e-4f) {
            return distance;   // straight up or down
        }
        float x = direction.x / along;
        float z = direction.z / along;
        float far = distance * along;
        float start = 0f;
        for (int i = 0; i < TRIES; i++) {
            if (start >= far || !collision.circleCast(from.x + x * start, from.z + z * start, x, z, far - start,
                    radius, from.y, mask, hit)) {
                return distance;
            }
            if (hit.entity != ignore) {
                return Math.min(distance, (start + hit.distance) / along);
            }
            start += hit.distance + 2f * radius + PAST;   // the collision knows no exception: look on behind it
        }
        return distance;
    }
}
