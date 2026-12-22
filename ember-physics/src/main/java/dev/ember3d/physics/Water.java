package dev.ember3d.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * A box of water (F3-082): dynamic bodies float and slow down in it, and characters wade and do not step in where it is
 * deep ({@code kit.character}). Its middle is the entity's position and its top the water's level; it is never turned,
 * and grows with the {@code Transform}'s scale. Make it reach below the ground it covers: the ground hides the rest.
 *
 * <p>From data: {@code "Water": { "halfExtents": [6, 1.5, 4] }}. The values may change while playing. It is no body: an
 * entity with a {@link RigidBody} too gets no water, with an error in the log. {@link WaterSurfaces} draws it. A
 * terrain brings and draws its own.
 */
@PublicApi
public final class Water {

    /** Half its width, height and depth in metres, each above 0. */
    public final Vector3 halfExtents = new Vector3(16f, 2f, 16f);
    /** Kilograms per cubic metre. A body with a smaller {@link RigidBody#density} floats. */
    public float density = 1000f;
    /** How much the water slows bodies and takes them along with its flow; with 0 they bob without end. */
    public float linearDrag = 0.6f;
    /** The same for its spin. */
    public float angularDrag = 0.4f;
    /** The current in metres per second; bodies in it are carried along and do not fall asleep. */
    public final Vector3 flow = new Vector3();
    /** Metres; from this depth on characters do not step in. */
    public float deep = 0.9f;
    /** Where in the box there is water, row by row along X; null for all of it. A terrain's lakes have it (F3-115). */
    transient boolean[] cells;
    transient int across;
}
