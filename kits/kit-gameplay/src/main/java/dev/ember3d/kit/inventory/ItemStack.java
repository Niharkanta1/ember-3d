package dev.ember3d.kit.inventory;

import dev.ember3d.core.PublicApi;

/** A count of one item (F3-046), as a loot roll returns it. */
@PublicApi
public record ItemStack(String item, int count) {
}
