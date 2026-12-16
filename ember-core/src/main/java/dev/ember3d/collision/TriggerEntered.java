package dev.ember3d.collision;

import dev.ember3d.core.PublicApi;

/**
 * An entity's collider started overlapping a trigger (F3-023); queued by {@link CollisionSystem}. The physics module
 * queues it for its own triggers too (F3-061).
 */
@PublicApi
public record TriggerEntered(int trigger, int entity) {
}
