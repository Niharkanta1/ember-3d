package dev.ember3d.render.internal;

import com.badlogic.gdx.math.Vector3;

/** Directions for the environment's tests. */
final class EnvironmentTestSupport {

    private EnvironmentTestSupport() {
    }

    /** From the world to a sun standing at these angles. */
    static Vector3 toSun(float yaw, float pitch) {
        return new Vector3(EnvironmentFile.falling(yaw, pitch)).scl(-1f);
    }
}
