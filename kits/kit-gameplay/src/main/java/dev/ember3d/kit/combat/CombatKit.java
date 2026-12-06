package dev.ember3d.kit.combat;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;

/** Registers the combat kit's components (F3-029) so prefabs can use them. */
@PublicApi
public final class CombatKit {

    private CombatKit() {
    }

    /** {@link Weapon}. */
    public static void register(ComponentRegistry registry) {
        registry.register(Weapon.class, Weapon::new);
    }
}
