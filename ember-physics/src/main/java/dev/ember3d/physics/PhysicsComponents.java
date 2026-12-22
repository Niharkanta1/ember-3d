package dev.ember3d.physics;

import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;

/**
 * Registers the physics components for prefabs and levels; a game's own setup calls it (F3-060). With them come the
 * property {@code body} of level nodes and map objects, and the drawing of shapes (F3-062), joints and ways (F3-063),
 * capsules (F3-064) and water (F3-082) in the dev tools.
 */
@PublicApi
public final class PhysicsComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        registry.register(RigidBody.class, RigidBody::new);
        registry.register(Joint.class, Joint::new);
        registry.register(PathMover.class, PathMover::new);
        registry.register(PathPoint.class, PathPoint::new);
        registry.register(CapsuleBody.class, CapsuleBody::new);
        registry.register(Water.class, Water::new);
        registry.register(Ragdoll.class, Ragdoll::new);
        registry.registerLevelWord(new BodyWord());
        registry.registerChildRule(RigidBody.class, b -> b.type == RigidBody.Type.KINEMATIC || b.trigger ? null
                : "a child's body must be KINEMATIC or a trigger; put others on the root");
        registry.registerDrawing(RigidBody.class, new BodyDrawing());
        registry.registerDrawing(Joint.class, new JointDrawing());
        registry.registerDrawing(PathMover.class, new PathMoverDrawing());
        registry.registerDrawing(CapsuleBody.class, new CapsuleDrawing());
        registry.registerDrawing(Water.class, new WaterDrawing());
        registry.registerDrawing(PathPoint.class, new PathPointDrawing());
    }
}
