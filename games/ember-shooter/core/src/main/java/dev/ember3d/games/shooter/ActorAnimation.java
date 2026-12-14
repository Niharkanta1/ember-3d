package dev.ember3d.games.shooter;

import com.badlogic.gdx.utils.IntFloatMap;
import dev.ember3d.animation.Animator;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterMotor;
import dev.ember3d.kit.common.Health;

/**
 * Picks each actor's clip (F3-033), in {@code UPDATE}: {@code Death_A} once when dead, {@code Dodge_Forward} while
 * dodging, {@code Hit_A} for {@link #HIT_SECONDS} after damage, {@code Running_A} while moving faster than
 * {@link #RUN_SPEED}, {@code Idle} otherwise. The scene calls {@link #hurt(int)} on {@code Damaged}.
 */
final class ActorAnimation extends EntitySystem {

    static final float HIT_SECONDS = 0.25f;
    static final float RUN_SPEED = 0.5f;

    private final IntFloatMap hurt = new IntFloatMap();

    ActorAnimation(World world) {
        super(Phase.UPDATE, world.family(Animator.class, CharacterMotor.class, Health.class));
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
        float left = hurt.get(entity, 0f);
        if (left > 0f) {
            left -= delta;
            if (left <= 0f) {
                hurt.remove(entity, 0f);
            } else {
                hurt.put(entity, left);
            }
        }
        if (m.dodging) {
            play(a, "Dodge_Forward", false, 1.6f);
        } else if (left > 0f) {
            play(a, "Hit_A", false, 1.5f);
        } else if (m.velocityX * m.velocityX + m.velocityZ * m.velocityZ > RUN_SPEED * RUN_SPEED) {
            play(a, "Running_A", true, 1f);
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
