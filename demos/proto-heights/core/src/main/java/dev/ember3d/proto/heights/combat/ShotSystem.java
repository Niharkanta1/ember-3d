package dev.ember3d.proto.heights.combat;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.Animator;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.Physics;
import dev.ember3d.proto.heights.component.Shot;
import dev.ember3d.proto.heights.component.Target;
import java.util.Objects;

/**
 * Moves shots in {@code FIXED}: each step a ray covers the way the shot goes, so no speed lets it pass through a
 * wall or the ground. A standing target that is met falls over.
 */
public final class ShotSystem extends EntitySystem {

    /** The clip a target plays when it is hit. */
    static final String FALL_CLIP = "Death_A";

    private final Physics physics;
    private final ShotListener listener;
    private final CastHit hit = new CastHit();
    private final Vector3 way = new Vector3();

    public ShotSystem(World world, Physics physics, ShotListener listener) {
        super(Phase.FIXED, world.family(Transform.class, Shot.class));
        this.physics = Objects.requireNonNull(physics, "physics");
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    @Override
    protected void process(int entity, float delta) {
        Shot shot = world().get(entity, Shot.class);
        Vector3 position = world().get(entity, Transform.class).position;
        float length = shot.velocity.len() * delta;
        way.set(shot.velocity).nor();
        if (length > 0f && physics.raycast(position, way, length, ~0, shot.shooter, hit)) {
            position.set(hit.point);
            Target target = world().get(hit.entity, Target.class);
            if (target != null && target.standing()) {
                bringDown(world(), hit.entity, target);
                listener.hit(hit.entity, hit.point);
            } else {
                listener.missed(hit.point);
            }
            world().destroy(entity);
            return;
        }
        position.mulAdd(shot.velocity, delta);
        shot.lifeLeft -= delta;
        if (shot.lifeLeft <= 0f) {
            listener.missed(position);
            world().destroy(entity);
        }
    }

    /** The target falls over and stays down for its time. */
    static void bringDown(World world, int entity, Target target) {
        target.downLeft = target.downSeconds;
        Animator animator = world.get(entity, Animator.class);
        if (animator != null) {
            animator.clip = FALL_CLIP;
            animator.loop = false;
        }
    }
}
