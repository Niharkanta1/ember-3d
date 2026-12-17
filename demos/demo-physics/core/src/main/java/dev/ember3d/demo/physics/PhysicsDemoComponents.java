package dev.ember3d.demo.physics;

import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;
import dev.ember3d.kit.character.CharacterKit;
import dev.ember3d.physics.PhysicsComponents;

/** The demo's components: the engine's, the physics module's and the kit's characters. */
public final class PhysicsDemoComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        new PhysicsComponents().register(registry);
        CharacterKit.register(registry);
    }
}
