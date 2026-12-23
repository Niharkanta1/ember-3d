package dev.ember3d.kit.selection;

import dev.ember3d.core.PublicApi;

/** A unit gave an order up (F3-145): its target is gone, or it cannot be reached. */
@PublicApi
public record OrderFailed(int entity, Order order) {
}
