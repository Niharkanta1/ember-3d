package dev.ember3d.data;

import dev.ember3d.core.PublicApi;

/** Published (immediately) after a prefab instance is complete, overrides and references applied (F3-003). */
@PublicApi
public record EntitySpawned(int entity, String prefab) {
}
