package dev.ember3d.kit.common;

import dev.ember3d.core.PublicApi;

/** Somebody stands again (F3-182); {@code helper} is who helped, or {@code World.NONE}. */
@PublicApi
public record StoodUp(int entity, int helper) {
}
