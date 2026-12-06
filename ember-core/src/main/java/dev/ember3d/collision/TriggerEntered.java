package dev.ember3d.collision;

import dev.ember3d.core.PublicApi;

/** An entity's collider started overlapping a trigger (F3-023); queued by {@link CollisionSystem}. */
@PublicApi
public record TriggerEntered(int trigger, int entity) {
}
