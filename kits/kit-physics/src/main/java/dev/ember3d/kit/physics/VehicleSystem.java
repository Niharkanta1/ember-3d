package dev.ember3d.kit.physics;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.vehicle.Surface;
import dev.ember3d.kit.vehicle.Vehicle;
import dev.ember3d.kit.vehicle.VehicleControl;
import dev.ember3d.kit.vehicle.Wheel;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.RigidBody;
import java.util.Objects;

/**
 * Drives every {@link Vehicle} (F3-138). Each wheel looks down with one ray: the spring pushes the car up from what it
 * finds, and the tyre holds, drives and brakes as far as grip and load allow. Add it before {@code PhysicsSystem} and
 * after whatever writes {@link VehicleControl}:
 *
 * <pre>{@code
 * world().addSystem(new PlayerDriverSystem(world(), context.input()));
 * world().addSystem(new VehicleSystem(world(), physics));
 * world().addSystem(new PhysicsSystem(world(), physics));
 * }</pre>
 */
@PublicApi
public final class VehicleSystem extends EntitySystem {

    private static final float GRAVITY = 9.81f;
    /** What is steeper than this is a wall and no ground. */
    private static final float FLATTEST = 0.35f;
    /** Of the sideways way that a tyre could stop in a step; all of it would shake. */
    private static final float SIDE_HOLD = 0.8f;
    /** A tyre that slides holds a little less. */
    private static final float SLIDING = 0.9f;
    /** Of the sideways grip that stays with the hand brake on. */
    private static final float HAND_BRAKE_SIDE = 0.5f;
    /** Slower than this, a car without gas is held where it is, and the brake begins to drive back. */
    private static final float STANDS = 0.6f;
    private static final float DRIFT_FROM = 3f;

    /** The layers that wheels stand on, a bit for each. */
    public int mask = ~0;

    private final Physics physics;
    private final IntArray children = new IntArray();
    private final IntArray wheels = new IntArray();
    private final CastHit hit = new CastHit();
    private final Vector3 up = new Vector3();
    private final Vector3 ahead = new Vector3();
    private final Vector3 middle = new Vector3();
    private final Vector3 velocity = new Vector3();
    private final Vector3 spin = new Vector3();
    private final Vector3 from = new Vector3();
    private final Vector3 down = new Vector3();
    private final Vector3 at = new Vector3();
    private final Vector3 arm = new Vector3();
    private final Vector3 along = new Vector3();
    private final Vector3 side = new Vector3();
    private final Vector3 push = new Vector3();
    private final Quaternion turn = new Quaternion();

    public VehicleSystem(World world, Physics physics) {
        super(Phase.FIXED, world.family(Vehicle.class, VehicleControl.class, Transform.class, RigidBody.class));
        this.physics = Objects.requireNonNull(physics, "physics");
    }

    @Override
    protected void process(int car, float delta) {
        if (!physics.hasBody(car)) {
            return;   // made by the next step
        }
        Vehicle v = world().get(car, Vehicle.class);
        VehicleControl c = world().get(car, VehicleControl.class);
        if (v.stop) {
            v.stop = false;
            v.steered = 0f;
            physics.setVelocity(car, 0f, 0f, 0f);
            physics.setSpin(car, 0f, 0f, 0f);
        }
        Transform t = world().get(car, Transform.class);
        t.getUp(up);
        t.getForward(ahead);
        middle.set(world().get(car, RigidBody.class).offset);
        t.rotation.transform(middle).add(t.position);
        physics.getVelocity(car, velocity);
        physics.getSpin(car, spin).scl(MathUtils.degreesToRadians);
        v.speed = velocity.dot(ahead);
        findWheels(car);
        steer(v, c, delta);

        int driven = 0;
        for (int i = 0; i < wheels.size; i++) {
            driven += world().get(wheels.get(i), Wheel.class).drives ? 1 : 0;
        }
        float mass = physics.getMass(car);
        float drive = drive(v, c);
        float brake = brake(v, c, drive);
        v.grounded = 0;
        v.sliding = 0f;
        for (int i = 0; i < wheels.size; i++) {
            Wheel w = world().get(wheels.get(i), Wheel.class);
            suspend(car, t, v, w, mass / wheels.size, delta);
            if (w.grounded) {
                v.grounded++;
                hold(car, v, c, w, mass / wheels.size, w.drives ? drive * mass / driven : 0f, brake, delta);
                v.sliding = Math.max(v.sliding, w.slip);
            } else {
                w.slip = 0f;
            }
        }
        if (v.grounded > 0) {
            v.airTime = 0f;
            float fast = v.speed / v.topSpeed;
            float press = -mass * GRAVITY * v.downforce * Math.min(1f, fast * fast);
            physics.addForce(car, up.x * press, up.y * press, up.z * press);
        } else {
            v.airTime += delta;
            level(car, v, delta);
        }
        written(v, drive);
        show(v, c, delta);
    }

    private void findWheels(int car) {
        wheels.clear();
        children.clear();
        world().transforms().getChildren(car, children);
        for (int i = 0; i < children.size; i++) {
            if (world().has(children.get(i), Wheel.class)) {
                wheels.add(children.get(i));
                Wheel w = world().get(children.get(i), Wheel.class);
                if (!w.known) {
                    w.rest.set(world().get(children.get(i), Transform.class).position);
                    w.known = true;
                }
            }
        }
    }

    private static void steer(Vehicle v, VehicleControl c, float delta) {
        float most = MathUtils.lerp(v.steer, v.steerFast, Math.min(1f, Math.abs(v.speed) / v.topSpeed));
        float wish = c.held ? 0f : MathUtils.clamp(c.steer, -1f, 1f) * most;
        float step = v.steerSpeed * delta;
        v.steered += MathUtils.clamp(wish - v.steered, -step, step);
    }

    /** What the engine adds in a second, in metres a second; below 0 back. */
    private static float drive(Vehicle v, VehicleControl c) {
        if (c.held) {
            return 0f;
        }
        if (c.brake > 0f && c.throttle <= 0f && v.speed < STANDS) {
            return -v.power * 0.6f * c.brake * Math.max(0f, 1f + Math.min(0f, v.speed) / v.reverseSpeed);
        }
        float part = Math.max(0f, v.speed) / v.topSpeed;
        return v.power * Math.min(1f, c.throttle) * Math.max(0f, 1f - part * part);
    }

    /** The same for what holds it back, against whatever way it goes. */
    private static float brake(Vehicle v, VehicleControl c, float drive) {
        if (c.held) {
            return v.brakes;
        }
        float brake = drive < 0f ? 0f : v.brakes * Math.min(1f, c.brake);
        if (drive == 0f && brake == 0f) {
            return Math.abs(v.speed) < STANDS ? v.brakes : v.rolling;
        }
        return brake;
    }

    /** Looks for the ground and pushes the car up from it. */
    private void suspend(int car, Transform t, Vehicle v, Wheel w, float mass, float delta) {
        float swing = MathUtils.PI2 * w.spring;
        float stiff = swing * swing;
        float droop = GRAVITY / stiff;      // where the spring pushes no more
        float start = w.travel + w.radius;
        from.set(w.rest).scl(t.scale);
        t.rotation.transform(from).add(t.position).mulAdd(up, start);
        down.set(up).scl(-1f);
        boolean found = physics.raycast(from, down, start + w.radius + droop, mask, car, hit);
        if (found && hit.normal.dot(up) < 0f) {
            hit.normal.scl(-1f);            // a mesh seen from below
        }
        w.grounded = found && hit.normal.dot(up) > FLATTEST;
        if (!w.grounded) {
            w.ground = World.NONE;
            w.load = 0f;
            w.lifted = Math.max(-droop, w.lifted - 2f * delta);
            return;
        }
        w.ground = hit.entity;
        w.contact.set(hit.point);
        w.normal.set(hit.normal);
        float lifted = start + w.radius - hit.distance;
        speedAt(hit.point);
        float closing = -at.dot(hit.normal);
        float force = GRAVITY + stiff * lifted + 2f * w.damping * swing * closing;
        if (lifted > w.travel) {
            force += 6f * stiff * (lifted - w.travel);   // it has gone as far as it can
        }
        w.lifted = Math.min(lifted, w.travel);
        w.load = Math.max(0f, force) * mass;
        float push = w.load * delta;
        physics.addImpulseAt(car, w.normal.x * push, w.normal.y * push, w.normal.z * push, w.contact.x, w.contact.y,
                w.contact.z);
    }

    /** How fast the car's body goes at a place, into {@link #at}. */
    private void speedAt(Vector3 place) {
        arm.set(place).sub(middle);
        at.set(spin).crs(arm).add(velocity);
    }

    /** What the tyre does along the ground. */
    private void hold(int car, Vehicle v, VehicleControl c, Wheel w, float mass, float drive, float brake,
            float delta) {
        along.set(ahead);
        if (w.steers) {
            along.rotate(up, -v.steered);
        }
        along.mulAdd(w.normal, -along.dot(w.normal)).nor();
        side.set(along).crs(w.normal);
        speedAt(w.contact);
        float goes = at.dot(along);
        float slides = at.dot(side);

        Surface s = w.ground == World.NONE || !world().isAlive(w.ground) ? null : world().get(w.ground, Surface.class);
        float grip = w.grip * (s == null ? 1f : s.grip);
        boolean locked = c.handBrake && w.handBrake && !c.held;
        float slow = (locked ? Math.max(brake, v.brakes) : brake) + (s == null ? 0f : s.drag * Math.abs(goes));
        float ahead = drive * delta - MathUtils.clamp(goes * mass, -slow * mass * delta, slow * mass * delta);
        float across = -slides * mass * SIDE_HOLD;

        float most = w.load * grip * delta;
        float sideMost = locked ? most * HAND_BRAKE_SIDE : most;
        float wants = (float) Math.sqrt(ahead * ahead + across * across);
        if (Math.abs(across) > sideMost || wants > most) {
            // The way ahead gives way first: a car that is braked in a bend still turns.
            across = MathUtils.clamp(across, -sideMost, sideMost) * SLIDING;
            float left = (float) Math.sqrt(Math.max(0f, most * most - across * across));
            ahead = MathUtils.clamp(ahead, -left, left);
        }
        w.slip = most <= 0f ? 0f : MathUtils.clamp((wants / most - 1f) * 0.5f, 0f, 1f);
        if (locked && Math.abs(goes) > DRIFT_FROM) {
            w.slip = Math.max(w.slip, 0.6f);
        }

        // Nearer to the middle's height it leans less.
        float height = arm.dot(up) * (1f - v.lean);
        arm.set(w.contact).mulAdd(up, -height);
        push.set(along).scl(ahead).mulAdd(side, across);
        physics.addImpulseAt(car, push.x, push.y, push.z, arm.x, arm.y, arm.z);
        if (!locked) {
            w.rolled = (w.rolled + goes / w.radius * MathUtils.radiansToDegrees * delta) % 360f;
        }
    }

    /** In the air: turns it upright, and lets it spin less. */
    private void level(int car, Vehicle v, float delta) {
        if (v.airLevel <= 0f || v.airTime < 0.1f) {
            return;
        }
        float ease = Math.min(1f, 2f * delta);
        // The axis that takes its up to the world's: up x Y.
        float wishX = -up.z * v.airLevel * MathUtils.radiansToDegrees;
        float wishZ = up.x * v.airLevel * MathUtils.radiansToDegrees;
        spin.scl(MathUtils.radiansToDegrees);
        physics.setSpin(car, spin.x + (wishX - spin.x) * ease, spin.y, spin.z + (wishZ - spin.z) * ease);
    }

    private void written(Vehicle v, float drive) {
        float along = Math.abs(v.speed);
        float flat = velocity.dst(up.x * velocity.dot(up), up.y * velocity.dot(up), up.z * velocity.dot(up));
        v.drift = flat < DRIFT_FROM || v.speed <= 0f ? 0f : (float) Math.toDegrees(Math.atan2(
                side.set(ahead).crs(up).dot(velocity), v.speed));
        if (v.speed < -STANDS) {
            v.gear = -1;
            v.revs = 0.25f + 0.6f * Math.min(1f, along / v.reverseSpeed);
            return;
        }
        if (along < STANDS) {
            v.gear = 0;
            v.revs = drive > 0f ? 0.5f : 0.15f;
            return;
        }
        // Each gear goes a little farther than the one before; up later than down, so that it does not hunt.
        float part = Math.min(0.999f, along / v.topSpeed);
        int wanted = 1 + (int) (part * v.gears);
        if (v.gear < 1 || wanted > v.gear || part * v.gears < v.gear - 1.25f) {
            v.gear = wanted;
        }
        float in = part * v.gears - (v.gear - 1);
        v.revs = MathUtils.clamp(0.4f + 0.6f * in, 0.2f, 1f);
    }

    /** Moves the wheels for the picture. */
    private void show(Vehicle v, VehicleControl c, float delta) {
        for (int i = 0; i < wheels.size; i++) {
            int entity = wheels.get(i);
            Wheel w = world().get(entity, Wheel.class);
            Transform t = world().get(entity, Transform.class);
            if (!w.grounded && !(c.handBrake && w.handBrake)) {
                w.rolled = (w.rolled + v.speed / w.radius * MathUtils.radiansToDegrees * delta) % 360f;
            }
            t.position.set(w.rest.x, w.rest.y + w.lifted, w.rest.z);
            t.rotation.set(Vector3.Y, w.steers ? -v.steered : 0f).mul(turn.set(Vector3.X, w.rolled));
        }
    }
}
