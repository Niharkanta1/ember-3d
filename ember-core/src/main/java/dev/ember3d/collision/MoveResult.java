package dev.ember3d.collision;

import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * The outcome of one {@link Collision#move(int, float, float)} (F3-023). {@link Collision} reuses one instance: it is
 * valid until the next move.
 */
@PublicApi
public final class MoveResult {

    /** Whether something blocked the move. */
    public boolean hit;
    /** The last entity that blocked it, or {@link World#NONE}. */
    public int entity = World.NONE;
    /** The direction out of what was hit (unit length when {@link #hit}). */
    public float normalX;
    public float normalZ;
    /** How far the mover really went, metres. */
    public float movedX;
    public float movedZ;

    void reset() {
        hit = false;
        entity = World.NONE;
        normalX = 0f;
        normalZ = 0f;
        movedX = 0f;
        movedZ = 0f;
    }
}
