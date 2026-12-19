package dev.ember3d.kit.common;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;

/**
 * Who is in a trigger now (F3-084), for systems that look instead of listening to {@link ZoneEntered}.
 * {@code PhysicsHits} (kit-physics) answers from physics; on {@code ember.collision} give {@code collision::inside}.
 */
@PublicApi
public interface TriggerQueries {

    /** Writes the entities in a trigger into {@code out} (cleared first) and returns how many. */
    int inside(int trigger, IntArray out);
}
