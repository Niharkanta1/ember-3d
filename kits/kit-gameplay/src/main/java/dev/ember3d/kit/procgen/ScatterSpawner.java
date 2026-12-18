package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * Makes the entity of a planned object (F3-079), ten a step as part of the area's build; usually the game's prefab
 * spawn, which also rolls an item's loot table. The streamer destroys the entity with its area.
 */
@PublicApi
@FunctionalInterface
public interface ScatterSpawner {

    /** Spawns {@code object} at rest; returns its entity, or {@code World.NONE} to place nothing. */
    int spawn(World world, Scattered object);
}
