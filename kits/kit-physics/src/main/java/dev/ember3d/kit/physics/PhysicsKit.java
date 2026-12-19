package dev.ember3d.kit.physics;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;

/** Registers the components of {@code kit-physics} (F3-087) so prefabs can use them. */
@PublicApi
public final class PhysicsKit {

    private PhysicsKit() {
    }

    /** {@link Breakable}. */
    public static void register(ComponentRegistry registry) {
        registry.register(Breakable.class, Breakable::new);
    }
}
