package dev.ember3d.nav;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * Makes an entity something agents walk round: a crate, a barrel, a parked cart. With a {@code Transform} and a
 * {@link MeshObstacleSystem} the navmesh is built anew without the ground it stands on. For things that lie still most
 * of the time; what always moves is better a {@link CrowdAgent}. Nobody walks on top of it. Plain data; may be changed
 * at any time.
 */
@PublicApi
public final class MeshObstacle {

    public enum Shape {
        /** Upright, of {@link #radius} and {@link #height}, whichever way the entity is turned. */
        CYLINDER,
        /** Of {@link #halfSize}, turned with the entity. */
        BOX
    }

    public Shape shape = Shape.CYLINDER;
    /** Metres. */
    public float radius = 0.5f;
    /** The whole height of a cylinder, metres; its middle is at the entity's position. */
    public float height = 1f;
    /** Half the lengths of a box's sides, metres; the entity's scale does not count. */
    public final Vector3 halfSize = new Vector3(0.5f, 0.5f, 0.5f);
    /** The shape's middle from the entity's position, turned with it, metres. */
    public final Vector3 offset = new Vector3();
    /** The mesh follows once it has moved further than this, metres, or turned by more than 15 degrees. */
    public float moveThreshold = 0.5f;
}
