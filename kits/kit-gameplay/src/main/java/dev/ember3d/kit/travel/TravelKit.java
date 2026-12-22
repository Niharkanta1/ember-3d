package dev.ember3d.kit.travel;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;

/** Registers {@link MapExit}, so maps and prefabs can use it (F3-126). {@code CommonKit} has the zone it needs. */
@PublicApi
public final class TravelKit {

    private TravelKit() {
    }

    public static void register(ComponentRegistry registry) {
        registry.register(MapExit.class, MapExit::new);
    }
}
