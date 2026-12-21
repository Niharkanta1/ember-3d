package dev.ember3d.nav;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;

/** Makes this module's components known to prefabs and levels. */
@PublicApi
public final class NavKit {

    private NavKit() {
    }

    /** Registers {@link CrowdAgent} and {@link MeshObstacle}; call it from the game's own {@code ComponentSetup}. */
    public static void register(ComponentRegistry registry) {
        registry.register(CrowdAgent.class, CrowdAgent::new);
        registry.register(MeshObstacle.class, MeshObstacle::new);
    }
}
