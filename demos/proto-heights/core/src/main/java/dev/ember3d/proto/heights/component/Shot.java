package dev.ember3d.proto.heights.component;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.World;

/** A shot in flight: a point that moves and is checked by a ray each step, so it cannot pass through anything. */
public final class Shot {

    /** Metres per second. */
    public final Vector3 velocity = new Vector3();
    /** Seconds before it counts as a miss. */
    public float lifeLeft = 1.5f;
    /** The entity that fired it, which its rays ignore. */
    public int shooter = World.NONE;
}
