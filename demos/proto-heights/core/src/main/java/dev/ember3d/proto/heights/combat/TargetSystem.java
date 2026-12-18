package dev.ember3d.proto.heights.combat;

import dev.ember3d.animation.Animator;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.proto.heights.component.Target;

/** Stands fallen targets up again after their time, in {@code UPDATE}. */
public final class TargetSystem extends EntitySystem {

    private static final String GET_UP_CLIP = "Lie_StandUp";
    private static final String STAND_CLIP = "Idle";

    public TargetSystem(World world) {
        super(Phase.UPDATE, world.family(Target.class));
    }

    @Override
    protected void process(int entity, float delta) {
        Target target = world().get(entity, Target.class);
        Animator animator = world().get(entity, Animator.class);
        if (target.downLeft > 0f) {
            target.downLeft -= delta;
            if (target.downLeft <= 0f) {
                target.downLeft = 0f;
                target.gettingUp = animator != null;
                play(animator, GET_UP_CLIP, false);
            }
        } else if (target.gettingUp && (animator == null || GET_UP_CLIP.equals(animator.playing) && animator.finished)) {
            target.gettingUp = false;
            play(animator, STAND_CLIP, true);
        }
    }

    private static void play(Animator animator, String clip, boolean loop) {
        if (animator != null) {
            animator.clip = clip;
            animator.loop = loop;
        }
    }
}
