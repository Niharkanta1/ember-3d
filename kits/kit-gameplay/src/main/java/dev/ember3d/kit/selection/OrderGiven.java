package dev.ember3d.kit.selection;

import dev.ember3d.core.PublicApi;

/** An order was given to so many units (F3-145). */
@PublicApi
public record OrderGiven(Order order, int units) {
}
