package dev.ember3d.collision;

import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * Marks an entity with a circle {@link Collider} as moved through {@link Collision#move(int, float, float)} (F3-023),
 * and keeps the result of its last move. Movers are blocked by non-trigger colliders that are not movers; movers never
 * block each other (kits push them apart). The fields are results: read them, do not set them.
 */
@PublicApi
public final class Mover {

    /** Whether the last move touched something that blocks. */
    public boolean hit;
    /** The last entity that blocked the last move, or {@link World#NONE}. */
    public int hitEntity = World.NONE;
    /** The direction out of what was hit (unit length when {@link #hit}). */
    public float normalX;
    public float normalZ;
}
