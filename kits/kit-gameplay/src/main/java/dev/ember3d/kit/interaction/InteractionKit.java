package dev.ember3d.kit.interaction;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;

/** Registers the interaction kit's components (F3-047) for prefab data. */
@PublicApi
public final class InteractionKit {

    private InteractionKit() {
    }

    public static void register(ComponentRegistry registry) {
        registry.register(Interactable.class, Interactable::new);
        registry.register(Interactor.class, Interactor::new);
    }
}
