package dev.ember3d.animation;

import dev.ember3d.animation.internal.Characters;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.render.Model;

/**
 * Runs the clips of entities with {@link RootMotion} in {@code FIXED} and writes what they move in each step (F3-068).
 * What is drawn is the pose between two steps, as with transforms. Other entities' clips run with the frame and need no
 * system.
 *
 * <p>Systems of a phase run in the order they were added: add this one before the {@code CharacterControllerSystem} and
 * the physics, so that a step's movement is used in the same step.
 */
@PublicApi
public final class RootMotionSystem extends EntitySystem {

    private final Characters characters;

    public RootMotionSystem(World world, Assets assets, EventBus events) {
        super(dev.ember3d.core.Phase.FIXED, world.family(Animator.class, RootMotion.class, Model.class));
        characters = Characters.of(world, assets, events);
    }

    @Override
    protected void process(int entity, float delta) {
        characters.step(world(), entity, delta);
    }
}
