package dev.ember3d.demo.physics;

import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;
import dev.ember3d.physics.PhysicsComponents;

/** The demo's components: the engine's and the physics module's. */
public final class PhysicsDemoComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        new PhysicsComponents().register(registry);
    }
}
