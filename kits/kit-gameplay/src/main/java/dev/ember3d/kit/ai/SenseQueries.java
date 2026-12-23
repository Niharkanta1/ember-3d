package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * What {@link PerceptionSystem} and {@link SwarmSystem} ask about the world around an enemy (F3-085).
 * {@code PhysicsSenses} (kit-physics) answers over heights; the systems' constructors with a {@code Collision} answer
 * on its plane.
 */
@PublicApi
public interface SenseQueries {

    /**
     * Whether a looker sees a target: a straight line from its eye to a part of the target meets nothing but actors.
     *
     * @param mask the layers that can block sight
     */
    boolean sees(int looker, Vector3 eye, int target, int mask);

    /**
     * Whether nothing but actors is on the straight line between two places (F3-130). Cover needs it; without it,
     * it throws.
     *
     * @param mask the layers that can block it
     */
    default boolean clear(Vector3 from, Vector3 to, int mask) {
        throw new UnsupportedOperationException(getClass().getName() + " has no clear(), which cover needs");
    }

    /** Whether something moves this entity as its {@code Intent} says; asked once, to report one that stands still. */
    default boolean canMove(int entity) {
        return true;
    }
}
