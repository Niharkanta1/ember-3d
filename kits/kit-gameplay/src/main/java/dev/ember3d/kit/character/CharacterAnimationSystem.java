package dev.ember3d.kit.character;

import com.badlogic.gdx.math.MathUtils;
import dev.ember3d.animation.AnimationStates;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;

/**
 * Sets the parameters of characters' state machines in {@code UPDATE}, see {@link CharacterAnimation} (F3-069). Add it
 * before the {@code AnimationStatesSystem}.
 */
@PublicApi
public final class CharacterAnimationSystem extends EntitySystem {

    public CharacterAnimationSystem(World world, EventBus events) {
        super(Phase.UPDATE, world.family(CharacterAnimation.class, AnimationStates.class, CharacterController.class));
        events.on(Jumped.class, j -> trigger(j.entity(), switch (j.kind()) {
            case AIR -> "airJump";
            case WALL -> "wallJump";
            default -> "jump";
        }));
        events.on(Landed.class, l -> {
            CharacterAnimation c = world.get(l.entity(), CharacterAnimation.class);
            if (c != null && l.speed() >= c.landSpeed) {
                trigger(l.entity(), "land");
            }
        });
    }

    private void trigger(int entity, String parameter) {
        AnimationStates states = world().has(entity, CharacterAnimation.class)
                ? world().get(entity, AnimationStates.class) : null;
        if (states != null && states.has(parameter)) {
            states.trigger(parameter);
        }
    }

    @Override
    protected void process(int entity, float delta) {
        AnimationStates states = world().get(entity, AnimationStates.class);
        if (states.state() == null) {
            return;   // the file is not read yet
        }
        CharacterController c = world().get(entity, CharacterController.class);
        set(states, "speed", (float) Math.sqrt(c.velocity.x * c.velocity.x + c.velocity.z * c.velocity.z));
        float sin = MathUtils.sinDeg(c.yaw);
        float cos = MathUtils.cosDeg(c.yaw);
        set(states, "ahead", c.velocity.x * sin + c.velocity.z * cos);
        set(states, "aside", c.velocity.z * sin - c.velocity.x * cos);
        set(states, "rise", c.velocity.y);
        set(states, "grounded", c.grounded);
        WallMoves walls = world().get(entity, WallMoves.class);
        set(states, "slide", walls != null && walls.sliding);
        LedgeGrab ledge = world().get(entity, LedgeGrab.class);
        set(states, "hang", ledge != null && ledge.hanging);
        set(states, "climb", ledge != null && ledge.climbing);
        set(states, "climbProgress", ledge != null && ledge.climbing ? ledge.progress : 0f);
    }

    private static void set(AnimationStates states, String parameter, float value) {
        if (states.has(parameter)) {
            states.set(parameter, value);
        }
    }

    private static void set(AnimationStates states, String parameter, boolean value) {
        if (states.has(parameter)) {
            states.set(parameter, value);
        }
    }
}
