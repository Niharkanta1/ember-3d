package dev.ember3d.kit.selection;

import dev.ember3d.core.PublicApi;

/** A unit has carried out an order (F3-145). */
@PublicApi
public record OrderDone(int entity, Order order) {
}
