package dev.ember3d.kit.selection;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;

/** Registers the components of this package (F3-145), so maps and prefabs can use them. */
@PublicApi
public final class SelectionKit {

    private SelectionKit() {
    }

    public static void register(ComponentRegistry registry) {
        registry.register(Selectable.class, Selectable::new).register(OrderQueue.class, OrderQueue::new);
    }
}
