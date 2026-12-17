package dev.ember3d.kit.character;

import dev.ember3d.core.PublicApi;

/** A character caught a ledge and hangs on it (F3-065); {@code ledge} is the entity it belongs to. */
@PublicApi
public record LedgeGrabbed(int entity, int ledge) {
}
