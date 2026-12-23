package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.vehicle.Surface;
import dev.ember3d.kit.vehicle.Vehicle;
import dev.ember3d.kit.vehicle.VehicleControl;
import dev.ember3d.kit.vehicle.Wheel;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.physics.RigidBody;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/** Cars on their wheels (F3-138, all criteria), with real physics. */
class VehicleTest {

    private final World world = new World(true);
    private final Physics physics = new Physics(world);
    private final TimeState time = new TimeState(1f / 60f);
    private final Vector3 v = new Vector3();

    VehicleTest() {
        world.addSystem(new VehicleSystem(world, physics));
        world.addSystem(new PhysicsSystem(world, physics));
    }

    private int box(float hx, float hy, float hz, float x, float y, float z) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y, z);
        world.add(e, new RigidBody()).halfExtents.set(hx, hy, hz);
        return e;
    }

    private int car(float x, float y, float z) {
        int car = world.create();
        world.add(car, new Transform()).teleport(x, y, z);
        RigidBody body = world.add(car, new RigidBody());
        body.type = RigidBody.Type.DYNAMIC;
        body.halfExtents.set(0.8f, 0.35f, 1.9f);
        body.offset.set(0f, 0.65f, 0f);
        body.mass = 900f;
        body.friction = 0.2f;
        body.linearDamping = 0f;
        world.add(car, new Vehicle());
        world.add(car, new VehicleControl());
        for (int i = 0; i < 4; i++) {
            int wheel = world.create();
            boolean front = i < 2;
            world.add(wheel, new Transform()).position.set(i % 2 == 0 ? 0.75f : -0.75f, 0.35f, front ? 1.25f : -1.25f);
            Wheel w = world.add(wheel, new Wheel());
            w.steers = front;
            w.handBrake = !front;
            world.transforms().setParent(wheel, car, false);
        }
        return car;
    }

    private void seconds(float seconds) {
        for (int i = 0; i < Math.round(seconds * 60f); i++) {
            world.runPhase(Phase.FIXED, time);
        }
    }

    private void until(int car, float speed) {
        for (int i = 0; vehicle(car).speed < speed; i++) {
            assertThat(i).as("tenths of a second to %s m/s, now %s, %s wheels down", speed, vehicle(car).speed,
                    vehicle(car).grounded).isLessThan(200);
            seconds(0.1f);
        }
    }

    private Transform at(int e) {
        return world.get(e, Transform.class);
    }

    private Vehicle vehicle(int car) {
        return world.get(car, Vehicle.class);
    }

    private VehicleControl control(int car) {
        return world.get(car, VehicleControl.class);
    }

    @Test
    void itStandsWhereItIsPut() {
        box(50f, 0.5f, 50f, 0f, -0.5f, 0f);
        int car = car(0f, 0.5f, 0f);
        seconds(2f);
        assertThat(physics.getVelocity(car, v).len()).isLessThan(0.05f);
        assertThat(at(car).getUp(v).y).isGreaterThan(MathUtils.cosDeg(1f));
        assertThat(at(car).position.y).as("on the ground").isBetween(-0.03f, 0.03f);
        Vector3 before = new Vector3(at(car).position);
        seconds(10f);
        assertThat(at(car).position.dst(before)).isLessThan(0.02f);
        assertThat(vehicle(car).grounded).isEqualTo(4);
        assertThat(vehicle(car).gear).isZero();
    }

    @Test
    void itReachesItsSpeedAndStops() {
        box(50f, 0.5f, 1500f, 0f, -0.5f, 1400f);
        int car = car(0f, 0f, 0f);
        control(car).throttle = 1f;
        seconds(20f);
        assertThat(vehicle(car).speed).isGreaterThan(0.9f * 45f);
        assertThat(vehicle(car).gear).isEqualTo(5);
        assertThat(Math.abs(at(car).position.x)).as("straight on").isLessThan(1f);
        control(car).throttle = 0f;
        control(car).brake = 1f;
        float took = 0f;
        while (vehicle(car).speed > 0.6f && took < 10f) {
            seconds(0.1f);
            took += 0.1f;
        }
        assertThat(took).isLessThan(5f);
        seconds(3f);
        assertThat(vehicle(car).speed).as("then it goes back").isLessThan(-3f);
        assertThat(vehicle(car).gear).isEqualTo(-1);
    }

    @Test
    void itTurnsWithoutTippingOverAndSlidesWithTheHandBrake() {
        box(400f, 0.5f, 400f, 0f, -0.5f, 0f);
        int car = car(0f, 0f, 0f);
        control(car).throttle = 1f;
        until(car, 22.5f);
        float highest = 0f;
        control(car).steer = 1f;
        control(car).throttle = 0.5f;
        for (int i = 0; i < 60; i++) {
            seconds(0.1f);
            assertThat(at(car).getUp(v).y).as("upright").isGreaterThan(0.97f);
            highest = Math.max(highest, Math.abs(vehicle(car).drift));
        }
        assertThat(highest).as("degrees of drift without the hand brake").isLessThan(15f);
        assertThat(at(car).position.x).as("to the right").isLessThan(0f);

        control(car).handBrake = true;
        float slid = 0f;
        for (int i = 0; i < 15; i++) {
            seconds(0.1f);
            slid = Math.max(slid, Math.abs(vehicle(car).drift));
        }
        assertThat(slid).as("degrees of drift with it").isGreaterThan(20f);
        assertThat(vehicle(car).sliding).isGreaterThan(0.3f);
        assertThat(at(car).getUp(v).y).isGreaterThan(0.95f);
    }

    @Test
    void itLandsOnItsWheels() {
        box(20f, 0.5f, 400f, 0f, -0.5f, 0f);
        int ramp = box(4f, 0.2f, 6f, 0f, 0.55f, 60f);
        at(ramp).setRotation(0f, -10f, 0f);
        at(ramp).position.y = 0.85f;
        int car = car(0f, 0f, 0f);
        control(car).throttle = 1f;
        float highest = 0f;
        float air = 0f;
        for (int i = 0; i < 100; i++) {
            seconds(0.1f);
            highest = Math.max(highest, at(car).position.y);
            air = Math.max(air, vehicle(car).airTime);
        }
        assertThat(highest).as("how high").isGreaterThan(1.5f);
        assertThat(air).as("seconds in the air").isGreaterThan(0.4f);
        assertThat(vehicle(car).grounded).isEqualTo(4);
        assertThat(at(car).getUp(v).y).isGreaterThan(0.99f);
        assertThat(vehicle(car).speed).isGreaterThan(30f);
    }

    @Test
    void halfTheGripTakesLongerToStop() {
        assertThat(way(0.5f) / way(1f)).isGreaterThan(1.6f);
    }

    /** Metres from 25 m/s to standing. */
    private float way(float grip) {
        float x = grip * 200f;
        int road = box(20f, 0.5f, 600f, x, -0.5f, 500f);
        world.add(road, new Surface()).grip = grip;
        int car = car(x, 0f, 0f);
        vehicle(car).brakes = 40f;   // so that the tyres are the limit
        control(car).throttle = 1f;
        until(car, 25f);
        control(car).throttle = 0f;
        control(car).brake = 1f;
        float from = at(car).position.z;
        for (int i = 0; i < 1200 && vehicle(car).speed > 0.6f; i++) {
            seconds(1f / 60f);
        }
        return at(car).position.z - from;
    }

    @Test
    void sixCarsMakeNoGarbage() {
        box(400f, 0.5f, 400f, 0f, -0.5f, 0f);
        for (int i = 0; i < 6; i++) {
            int car = car(i * 6f, 0f, 0f);
            control(car).throttle = 0.5f;
            control(car).steer = 0.6f;
        }
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = 0;
        long nanos = Long.MAX_VALUE;
        for (int i = 0; i < 900; i++) {
            long before = threads.getThreadAllocatedBytes(id);
            long begun = System.nanoTime();
            world.runPhase(Phase.FIXED, time);
            long took = System.nanoTime() - begun;
            if (i >= 600) {
                allocated += threads.getThreadAllocatedBytes(id) - before;
                nanos = Math.min(nanos, took);
            }
        }
        System.out.println("6 cars with physics: " + nanos / 1e6 + " ms a step at best");
        assertThat(allocated).as("bytes in 300 steps, less than an object each").isLessThan(300L * 16L);
    }
}
