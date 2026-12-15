package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;

/** A copy of a {@code Transform}'s position, rotation and scale (F3-055). Equal only when every number is the same. */
record Pose(float x, float y, float z, float qx, float qy, float qz, float qw, float sx, float sy, float sz) {

    static Pose of(Transform t) {
        return of(t.position, t.rotation, t.scale);
    }

    static Pose of(Vector3 position, Quaternion rotation, Vector3 scale) {
        return new Pose(position.x, position.y, position.z, rotation.x, rotation.y, rotation.z, rotation.w, scale.x,
                scale.y, scale.z);
    }

    /** Sets the transform to this pose at once, without blending from the old one. */
    void applyTo(Transform t) {
        t.position.set(x, y, z);
        t.rotation.set(qx, qy, qz, qw);
        t.scale.set(sx, sy, sz);
        t.skipInterpolation();
    }

    Quaternion rotation() {
        return new Quaternion(qx, qy, qz, qw);
    }
}
