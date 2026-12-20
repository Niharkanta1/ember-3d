package dev.ember3d.games.tumble;

import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;
import dev.ember3d.kit.character.CharacterKit;
import dev.ember3d.kit.combat.CombatKit;
import dev.ember3d.kit.common.CommonKit;
import dev.ember3d.kit.physics.PhysicsKit;
import dev.ember3d.physics.PhysicsComponents;

/**
 * Every component the game's prefabs and places create: the physics module's, the kits' characters, health and
 * weapons, and breakable props. The Android release build keeps exactly these through R8.
 */
public final class TumbleComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        new PhysicsComponents().register(registry);
        CharacterKit.register(registry);
        CommonKit.register(registry);
        CombatKit.register(registry);
        PhysicsKit.register(registry);
    }
}
