package dev.ember3d.kit.ai;

import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * One state of a {@link Brain} (F3-030), shared by every entity in it: keep per-entity data in components. A lambda
 * is enough for a state that only decides when to leave.
 */
@PublicApi
@FunctionalInterface
public interface AiState {

    /** Called when an entity enters the state (also its first state). */
    default void enter(int entity, World world) {
    }

    /** Called every fixed step; returns the next state's name, or null to stay. */
    String update(int entity, World world, float delta);

    /** Called when an entity leaves the state. */
    default void exit(int entity, World world) {
    }
}
