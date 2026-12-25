package dev.ember3d.kit.cover;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;

/** Registers the cover kit's component (F3-162) so prefabs can use it. */
@PublicApi
public final class CoverKit {

    private CoverKit() {
    }

    /** {@link CoverMover}. */
    public static void register(ComponentRegistry registry) {
        registry.register(CoverMover.class, CoverMover::new);
    }
}
