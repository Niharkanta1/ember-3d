package dev.ember3d.demo.physics;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntFloatMap;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.CapsuleMove;
import dev.ember3d.physics.Physics;

/**
 * Walks every {@link CapsuleBody} round a circle about a centre, with gravity, through {@link Physics#moveCapsule}
 * (F3-076): over the bumps and up and down the slope of "Hills". Runs before the {@code PhysicsSystem}.
 */
final class CircleWalkerSystem extends EntitySystem {

    private static final float SPEED = 2.5f;
    private static final float GRAVITY = -9.8f;

    private final Physics physics;
    private final Vector3 centre;
    private final Vector3 velocity = new Vector3();
    private final CapsuleMove out = new CapsuleMove();
    /** Each walker's falling speed, in m/s. */
    private final IntFloatMap falling = new IntFloatMap();
    private int sliding;

    CircleWalkerSystem(World world, Physics physics, Vector3 centre) {
        super(Phase.FIXED, world.family(Transform.class, CapsuleBody.class));
        this.physics = physics;
        this.centre = centre;
    }

    /** How many walkers slid down ground too steep for them in the last step. */
    int sliding() {
        return sliding;
    }

    @Override
    protected void begin() {
        sliding = 0;
    }

    @Override
    protected void process(int entity, float delta) {
        if (!physics.hasCapsule(entity)) {
            return;   // made in the next physics step
        }
        Transform t = world().get(entity, Transform.class);
        float dx = t.position.x - centre.x;
        float dz = t.position.z - centre.z;
        float length = (float) Math.max(1e-3, Math.hypot(dx, dz));
        float down = falling.get(entity, 0f) + GRAVITY * delta;
        velocity.set(-dz / length * SPEED, down, dx / length * SPEED);   // round, anticlockwise seen from above
        physics.moveCapsule(entity, velocity, falling.get(entity, 0f) == 0f, delta, out);
        falling.put(entity, out.grounded ? 0f : down);
        if (out.sliding) {
            sliding++;
        }
    }
}
