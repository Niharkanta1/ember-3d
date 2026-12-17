package dev.ember3d.demo.physics;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.animation.AnimationEvent;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.animation.AnimationStates;
import dev.ember3d.app.EngineContext;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.particles.ParticleEffect;
import dev.ember3d.physics.RigidBody;

/**
 * What the character of "Works" does besides moving (F3-068): throwing with the upper body while the legs run on, the
 * ball leaving the hand at the clip's {@code release}; a dodge that goes as far as its clip; dust at every {@code step}.
 * The moments and the dodge's root motion are in {@code anim.dummy}; which clip plays when is in {@code asm.walker}
 * (F3-069).
 */
final class WalkerMotions {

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
        if (context.input().justPressed("pitch")) {
            world.get(walker, AnimationLayer.class).play("Throw");
        }
        if (context.input().justPressed("dodge")) {
            world.get(walker, AnimationStates.class).trigger("dodge");
        }
    }

    /** Takes the balls away. */
    void clear() {
        for (int i = 0; i < balls.size; i++) {
            world.destroy(balls.get(i));
        }
        balls.clear();
    }
}
