package dev.ember3d.kit.combat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;

/**
 * What {@link ProjectileSystem} asks of a game's collision (F3-084). {@code PhysicsShots} (kit-physics) answers from
 * physics; games on {@code ember.collision} give their {@code Collision} and need none.
 */
@PublicApi
public interface ShotQueries {

    /**
     * Finds the first thing on a shot's way that can stop a shot: no triggers.
     *
     * @param direction of any length but 0
     * @param distance in metres; with 0, what is at {@code from}
     * @param mask the layers that count (bit {@code 1 << layer})
     * @param ignore entities the shot passes through, such as its shooter; may be empty, or name ones that are gone
     */
    boolean raycast(Vector3 from, Vector3 direction, float distance, int mask, IntArray ignore, ShotHit out);

    /** The same for a ball of {@code radius} metres, above 0, whose centre starts at {@code from}. */
    boolean sphereCast(Vector3 from, float radius, Vector3 direction, float distance, int mask, IntArray ignore,
            ShotHit out);

    /** Pushes an entity with newton seconds at a place in the world; does nothing to what does not move by itself. */
    default void push(int entity, Vector3 impulse, Vector3 at) {
    }

    /** Whether an entity can move, so that a mark on it would stay behind in the air. */
    default boolean moves(int entity) {
        return false;
    }
}
