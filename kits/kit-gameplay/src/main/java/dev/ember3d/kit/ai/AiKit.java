package dev.ember3d.kit.ai;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;

/** Registers the AI kit's components (F3-030) so prefabs can use them. */
@PublicApi
public final class AiKit {

    private AiKit() {
    }

    /** {@link Senses}, {@link Brain}, {@link Swarm} and {@link Walker}. */
    public static void register(ComponentRegistry registry) {
        registry.register(Senses.class, Senses::new)
                .register(Brain.class, Brain::new)
                .register(Swarm.class, Swarm::new)
                .register(Walker.class, Walker::new);
    }
}
