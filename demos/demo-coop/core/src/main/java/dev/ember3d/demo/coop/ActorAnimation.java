package dev.ember3d.demo.coop;

import com.badlogic.gdx.utils.IntFloatMap;
import dev.ember3d.animation.Animator;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterMotor;
import dev.ember3d.kit.common.Health;
import java.util.function.IntPredicate;

/** Picks each actor's clip (F3-182), in {@code UPDATE}; the scene calls {@link #hurt(int)} on {@code Damaged}. */
final class ActorAnimation extends EntitySystem {

    private static final float HIT_SECONDS = 0.25f;
    private static final float RUN_SPEED = 0.5f;

    private final IntFloatMap hurt = new IntFloatMap();
    private final IntPredicate helps;

    /** @param helps whether somebody is helping another up */
    ActorAnimation(World world, IntPredicate helps) {
        super(Phase.UPDATE, world.family(Animator.class, CharacterMotor.class, Health.class));
        this.helps = helps;
    }

    void hurt(int entity) {
        hurt.put(entity, HIT_SECONDS);
    }

    @Override
    protected void process(int entity, float delta) {
        Animator a = world().get(entity, Animator.class);
        if (world().get(entity, Health.class).dead) {
            hurt.remove(entity, 0f);
            play(a, "Death_A", false, 1f);
            return;
        }
        CharacterMotor m = world().get(entity, CharacterMotor.class);
        float left = hurt.get(entity, 0f) - delta;
        if (left > 0f) {
            hurt.put(entity, left);
        } else {
            hurt.remove(entity, 0f);
        }
        if (m.dodging) {
            play(a, "Dodge_Forward", false, 1.6f);
        } else if (left > 0f) {
            play(a, "Hit_A", false, 1.5f);
        } else if (m.velocityX * m.velocityX + m.velocityZ * m.velocityZ > RUN_SPEED * RUN_SPEED) {
            play(a, "Running_A", true, 1f);
        } else if (helps.test(entity)) {
            play(a, "PickUp", true, 0.8f);
        } else {
            play(a, "Idle", true, 1f);
        }
    }

    private static void play(Animator a, String clip, boolean loop, float speed) {
        if (!clip.equals(a.clip)) {
            a.clip = clip;
            a.loop = loop;
            a.speed = speed;
        }
    }
}
