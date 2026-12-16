package dev.ember3d.physics;

import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;

/**
 * Steps {@link Physics} in {@code FIXED} and frees it when the world is cleared (F3-060). Add systems that move
 * kinematic bodies before it.
 */
@PublicApi
public final class PhysicsSystem extends EntitySystem {

    private final Physics physics;
    /** The step's length; 0 before there was a body, when there is nothing to move. */
    private float delta;

    public PhysicsSystem(World world, Physics physics) {
        super(Phase.FIXED, world.family(RigidBody.class, Transform.class));
        this.physics = physics;
        physics.attachSystem(world);
    }

    @Override
    protected void process(int entity, float delta) {
        this.delta = delta;   // all bodies move together in end()
    }

    @Override
    protected void end() {
        physics.step(delta);
    }

    @Override
    protected void removed() {
        physics.dispose();
    }
}
