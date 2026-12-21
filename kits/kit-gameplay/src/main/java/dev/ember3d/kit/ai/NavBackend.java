package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * Finds ways for {@link Walker}s (F3-100), so that brains need not know what finds them: {@link GridNavBackend} on a
 * {@code NavGrid}, or {@code NavMeshBackend} (kit-nav) on a navmesh. Points are at the feet, in metres.
 *
 * <p>{@code kind} is a number for what a walker can do and likes; what it means the backend's own table says. One it
 * does not know counts as 0, with a warning.
 */
@PublicApi
public interface NavBackend {

    /**
     * Finds a way. A search, which takes longer the farther it is: not for each step.
     *
     * @param out the way, from {@code from} to {@code to} or, {@link Way#partial}, as near to it as the backend can
     *         tell; empty without one
     * @return whether there is a way, a partial one included
     */
    boolean findWay(Vector3 from, Vector3 to, int kind, Way out);

    /** The nearest point within about 2 m that can be walked on; {@code out} may be {@code point}. */
    boolean nearestWalkable(Vector3 point, int kind, Vector3 out);

    /** Whether one can walk straight from one point to the other, without links and round nothing. */
    boolean walkableStraight(Vector3 from, Vector3 to, int kind);

    /** A point to walk to at most {@code radius} metres from another; most often there is a way to it. */
    boolean randomWalkable(Vector3 around, float radius, int kind, RandomXS128 random, Vector3 out);

    /** Another number whenever ways may have changed, so that walkers look for theirs again. */
    default int version() {
        return 0;
    }
}
