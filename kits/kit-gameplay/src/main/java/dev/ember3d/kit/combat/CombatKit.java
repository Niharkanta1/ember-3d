package dev.ember3d.kit.combat;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;

/** Registers the combat kit's components (F3-029) so prefabs can use them. */
@PublicApi
public final class CombatKit {

    private CombatKit() {
    }

    /** {@link Weapon}, {@link Ammo}, {@link ReloadSteps}, {@link Recoil} and {@link HitParts}. */
    public static void register(ComponentRegistry registry) {
        registry.register(Weapon.class, Weapon::new)
                .register(Ammo.class, Ammo::new)   // F3-129
                .register(ReloadSteps.class, ReloadSteps::new)   // F3-163
                .register(Recoil.class, Recoil::new)
                .register(HitParts.class, HitParts::new);
    }
}
