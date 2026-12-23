package dev.ember3d.kit.equipment;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;

/** Registers the equipment kit's component (F3-135) for prefab data. */
@PublicApi
public final class EquipmentKit {

    private EquipmentKit() {
    }

    public static void register(ComponentRegistry registry) {
        registry.register(Equipment.class, Equipment::new);
    }
}
