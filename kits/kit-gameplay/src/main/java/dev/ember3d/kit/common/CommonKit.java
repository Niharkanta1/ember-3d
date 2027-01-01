package dev.ember3d.kit.common;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;

/** Registers the common kit's components (F3-008; Ember2D F-021) so prefabs can use them. */
@PublicApi
public final class CommonKit {

    private CommonKit() {
    }

    /** Health, Team, Lifetime, Spawner, HitFlash, and (F3-029) Hitbox, Hurtbox and TriggerZone, and (F3-030) Intent. */
    public static void register(ComponentRegistry registry) {
        registry.register(Health.class, Health::new)
                .register(Team.class, Team::new)
                .register(Lifetime.class, Lifetime::new)
                .register(Spawner.class, Spawner::new)
                .register(Downed.class, Downed::new)
                .register(HitFlash.class, HitFlash::new)
                .register(Hitbox.class, Hitbox::new)
                .register(Hurtbox.class, Hurtbox::new)
                .register(TriggerZone.class, TriggerZone::new)
                .register(Intent.class, Intent::new);
    }
}
