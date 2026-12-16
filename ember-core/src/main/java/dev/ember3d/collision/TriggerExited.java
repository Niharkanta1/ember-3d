package dev.ember3d.collision;

import dev.ember3d.core.PublicApi;

/**
 * An entity's collider stopped overlapping a trigger, or one of the two was destroyed or lost its collider (F3-023);
 * queued by {@link CollisionSystem}. The physics module queues it for its own triggers too (F3-061).
 */
@PublicApi
public record TriggerExited(int trigger, int entity) {
}
