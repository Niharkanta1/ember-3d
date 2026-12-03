package dev.ember3d.kit.common;

import dev.ember3d.core.PublicApi;

/** A spawner created an instance (F-021). */
@PublicApi
public record Spawned(int spawner, int entity) {
}
