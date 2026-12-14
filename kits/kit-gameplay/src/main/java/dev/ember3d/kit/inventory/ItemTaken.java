package dev.ember3d.kit.inventory;

import dev.ember3d.core.PublicApi;

/** A collector took a pickup (F3-046); {@code count} is how many fitted into its inventory. */
@PublicApi
public record ItemTaken(int taker, String item, int count) {
}
