package dev.ember3d.physics;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;

/**
 * Registers the physics components for prefabs and levels; a game's own setup calls it (F3-060). With them come the
 * property {@code body} of level nodes and map objects and the drawing of the shapes in the dev tools (F3-062).
 */
@PublicApi
public final class PhysicsComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        registry.register(RigidBody.class, RigidBody::new);
        registry.registerLevelWord(new BodyWord());
        registry.registerDrawing(RigidBody.class, new BodyDrawing());
    }
}
