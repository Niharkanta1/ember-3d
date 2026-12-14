package dev.ember3d.kit.stats;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;

/** Registers the stats kit's component (F3-045) so prefabs can add it as {@code "Stats": {}}. */
@PublicApi
public final class StatsKit {

    private StatsKit() {
    }

    public static void register(ComponentRegistry registry) {
        registry.register(Stats.class, Stats::new);
    }
}
