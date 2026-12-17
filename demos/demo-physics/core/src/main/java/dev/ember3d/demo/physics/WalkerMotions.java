package dev.ember3d.demo.physics;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.animation.AnimationEvent;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.animation.Animator;
import dev.ember3d.app.EngineContext;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.particles.ParticleEffect;
import dev.ember3d.physics.RigidBody;

/**
 * What the character of "Works" shows (F3-068): idle, and walk and run mixed by its speed; throwing with the upper body
 * while the legs run on, the ball leaving the hand at the clip's {@code release}; a dodge that goes as far as its clip;
 * dust at every {@code step}. The moments and the dodge's root motion are in {@code anim.dummy}.
 */
final class WalkerMotions {

    private static final String WALK = "Walking_A";
    private static final String RUN = "Running_A";
    private static final String DODGE = "Dodge_Backward";
    /** Metres per second at which the feet do not slide, at the character's scale. */
    private static final float WALK_SPEED = 0.62f;
    private static final float RUN_SPEED = 3.4f;
    private static final float THROW_SPEED = 9f;
    private static final int MOST_BALLS = 12;

    private final EngineContext context;
    private final World world;
    private final Vector3 hand = new Vector3();
    private final Vector3 ahead = new Vector3();
    private final IntArray balls = new IntArray();
    private int walker = World.NONE;

    WalkerMotions(EngineContext context, World world) {
        this.context = context;
        this.world = world;
        ParticleEffect dust = new ParticleEffect()
                .setColors(new Color(0.8f, 0.75f, 0.65f, 0.5f), new Color(0.8f, 0.75f, 0.65f, 0f))
                .setSizes(0.1f, 0.35f).setSpeed(0.2f, 0.8f).setLifetime(0.25f, 0.5f);
        dust.additive = false;
        dust.count = 4;
        dust.spread = 70f;
        context.particles().define("dust", dust);
        context.events().on(AnimationEvent.class, this::passed);
    }

    private void passed(AnimationEvent e) {
        if (e.entity() != walker) {
            return;
        }
        Transform t = world.get(walker, Transform.class);
        CharacterController c = world.get(walker, CharacterController.class);
        if (e.name().equals("step") && c.grounded) {
            context.particles().burst("dust", t.position.x, t.position.y + 0.05f, t.position.z, 0f, 1f, 0f);
        } else if (e.name().equals("release")) {
            t.getForward(ahead);
            hand.set(-ahead.z, 0f, ahead.x).scl(0.3f).mulAdd(ahead, 0.5f).add(t.position).add(0f, 1.1f, 0f);
            int ball = context.prefabs().spawn(world, "prefab.thrown", hand.x, hand.y, hand.z);
            world.get(ball, RigidBody.class).startVelocity.set(ahead).scl(THROW_SPEED).add(c.velocity)
                    .add(0f, 2.5f, 0f);
            balls.add(ball);
            if (balls.size > MOST_BALLS) {
                world.destroy(balls.removeIndex(0));
            }
        }
    }

    /** Once a frame, with the character there is now or {@link World#NONE}. */
    void update(int walker) {
        this.walker = walker;
        if (walker == World.NONE) {
            return;
        }
        Animator a = world.get(walker, Animator.class);
        AnimationLayer upper = world.get(walker, AnimationLayer.class);
        CharacterController c = world.get(walker, CharacterController.class);
        if (context.input().justPressed("pitch")) {
            upper.play("Throw");
        }
        boolean dodging = DODGE.equals(a.clip) && !a.finished;
        if (context.input().justPressed("dodge") && c.grounded && !dodging) {
            show(a, DODGE, null, 0f, 1f);
            a.loop = false;
            a.fade = 0.05f;
            a.restart();
            return;
        }
        if (dodging) {
            return;
        }
        float speed = (float) Math.hypot(c.velocity.x, c.velocity.z);
        a.fade = 0.15f;
        a.loop = true;
        if (!c.grounded && c.airTime > 0.08f) {
            show(a, "Jump_Idle", null, 0f, 1f);
        } else if (speed < 0.15f) {
            show(a, "Idle", null, 0f, 1f);
        } else {
            float run = Math.max(0f, Math.min(1f, (speed - WALK_SPEED) / (RUN_SPEED - WALK_SPEED)));
            show(a, WALK, RUN, run, speed / (WALK_SPEED + (RUN_SPEED - WALK_SPEED) * run));
        }
    }

    private static void show(Animator a, String clip, String blendClip, float blend, float speed) {
        a.clip = clip;
        a.blendClip = blendClip;
        a.blend = blend;
        a.speed = speed;
    }

    /** Takes the balls away. */
    void clear() {
        for (int i = 0; i < balls.size; i++) {
            world.destroy(balls.get(i));
        }
        balls.clear();
    }
}
