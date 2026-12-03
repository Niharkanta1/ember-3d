package dev.ember3d.kit.common;

import dev.ember3d.core.PublicApi;

/** Health reached 0 (F-021); published exactly once per entity. The killer is World.NONE when unknown. */
@PublicApi
public record Died(int entity, int killer) {
}
