package dev.ember3d.physics;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;

/** Registers the physics components for prefabs and levels; a game's own setup calls it (F3-060). */
@PublicApi
public final class PhysicsComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        registry.register(RigidBody.class, RigidBody::new);
    }
}
