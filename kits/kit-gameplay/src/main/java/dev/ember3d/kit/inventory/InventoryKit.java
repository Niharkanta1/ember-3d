package dev.ember3d.kit.inventory;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;

/** Registers the inventory kit's components (F3-046) for prefab data. */
@PublicApi
public final class InventoryKit {

    private InventoryKit() {
    }

    public static void register(ComponentRegistry registry) {
        registry.register(Inventory.class, Inventory::new);
        registry.register(Collector.class, Collector::new);
        registry.register(Pickup.class, Pickup::new);
        registry.register(LootDrop.class, LootDrop::new);
        registry.register(Container.class, Container::new);
    }
}
