package dev.ember3d.demo.ground;

import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;
import dev.ember3d.kit.ai.AiKit;
import dev.ember3d.kit.character.CharacterKit;
import dev.ember3d.kit.combat.CombatKit;
import dev.ember3d.kit.common.CommonKit;
import dev.ember3d.kit.physics.PhysicsKit;
import dev.ember3d.physics.PhysicsComponents;

/**
 * The demo's components: the engine's, the physics module's, the kit's characters, shots, health and AI, and
 * breakable props.
 */
public final class GroundDemoComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        new PhysicsComponents().register(registry);
        CharacterKit.register(registry);
        CommonKit.register(registry);
        CombatKit.register(registry);
        AiKit.register(registry);
        PhysicsKit.register(registry);
    }
}
