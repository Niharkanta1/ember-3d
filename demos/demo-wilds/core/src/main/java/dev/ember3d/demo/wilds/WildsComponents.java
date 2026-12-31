package dev.ember3d.demo.wilds;

import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;
import dev.ember3d.kit.ai.AiKit;
import dev.ember3d.kit.character.CharacterKit;
import dev.ember3d.kit.combat.CombatKit;
import dev.ember3d.kit.common.CommonKit;
import dev.ember3d.kit.interaction.InteractionKit;
import dev.ember3d.nav.NavKit;
import dev.ember3d.kit.physics.PhysicsKit;
import dev.ember3d.kit.vehicle.VehicleKit;
import dev.ember3d.physics.PhysicsComponents;

/** The demo's components: the engine's, the modules' and the kits'. */
public final class WildsComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        new PhysicsComponents().register(registry);
        PhysicsKit.register(registry);
        NavKit.register(registry);
        CharacterKit.register(registry);
        CommonKit.register(registry);
        CombatKit.register(registry);
        AiKit.register(registry);
        InteractionKit.register(registry);
        VehicleKit.register(registry);
        registry.register(Fighter.class, Fighter::new);
        registry.register(Round.class, Round::new);
    }
}
