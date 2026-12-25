package dev.ember3d.demo.fpshd;

import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;
import dev.ember3d.kit.ai.AiKit;
import dev.ember3d.kit.character.CharacterKit;
import dev.ember3d.kit.combat.CombatKit;
import dev.ember3d.kit.common.CommonKit;
import dev.ember3d.kit.cover.CoverKit;
import dev.ember3d.kit.physics.PhysicsKit;
import dev.ember3d.nav.NavKit;
import dev.ember3d.physics.PhysicsComponents;

/** The demo's components: the engine's, the modules' and the kit's. */
public final class FpsHdComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        new PhysicsComponents().register(registry);
        PhysicsKit.register(registry);
        NavKit.register(registry);
        CharacterKit.register(registry);
        CommonKit.register(registry);
        CombatKit.register(registry);
        AiKit.register(registry);
        CoverKit.register(registry);
    }
}
