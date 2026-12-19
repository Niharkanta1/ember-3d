package dev.ember3d.kit.common;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;

/**
 * What {@link HitSystem} and area damage ask of a game's collision (F3-084). {@code PhysicsHits} (kit-physics) answers
 * from physics; games on {@code ember.collision} give their {@code Collision} and need none.
 */
@PublicApi
public interface HitQueries {

    /** Whether two entities overlap or touch; false if one has nothing to collide with. */
    boolean overlaps(int a, int b);

    /**
     * Finds what a ball touches: clears {@code out}, adds each entity once and returns how many.
     *
     * @param mask the layers that count (bit {@code 1 << layer})
     */
    int overlapSphere(Vector3 centre, float radius, int mask, IntArray out);
}
