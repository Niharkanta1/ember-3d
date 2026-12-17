package dev.ember3d.kit.character;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.common.Intent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** How a character feels, on a plain backend without physics (F3-064, criterion 9). */
class ControllerTest {

    private static final float STEP = 1f / 60f;

    /** What the flat backend needs; any component would do. */
    public static final class Feet {
    }

    /** A plane at y = 0 that ends at x = 10, may move along X, and has a wall at z = 5. */
    private static final class Flat implements CharacterBackend {
        final World world;
        float carries;
        float turns;

        Flat(World world) {
            this.world = world;
        }

        @Override
        public Class<?> marker() {
            return Feet.class;
        }

        @Override
        public boolean move(int entity, Vector3 velocity, boolean stick, float delta, CharacterMove out) {
            Vector3 p = world.get(entity, Transform.class).position;
            float x = p.x;
            float y = p.y;
            float z = p.z;
            p.mulAdd(velocity, delta);
            p.x += stick ? carries * delta : 0f;
            out.wall = World.NONE;
            out.wallNormal.setZero();
            if (p.z > 5f) {
                p.z = 5f;
                out.wall = 99;
                out.wallNormal.set(0f, 0f, -1f);
            }
            boolean over = p.x < 10f;
            out.grounded = over && p.y <= (stick ? 0.3f : 0f);
            if (out.grounded) {
                p.y = 0f;
            }
            out.ground = out.grounded ? 7 : World.NONE;
            out.groundVelocity.set(out.grounded ? carries : 0f, 0f, 0f);
            out.turned = stick ? turns : 0f;
            out.moved.set(p.x - x - (stick ? carries * delta : 0f), p.y - y, p.z - z);
            return true;
        }

        @Override
        public boolean fits(int entity, Vector3 feet) {
            return true;
        }

        @Override
        public boolean cast(int entity, Vector3 from, Vector3 to, float radius, int mask, CharacterHit out) {
            return false;
        }
    }

    private final World world = new World(false);
    private final DefaultEventBus events = new DefaultEventBus(false);
    private final Flat flat = new Flat(world);
    private final TimeState time = new TimeState(STEP);
    private final List<Object> seen = new ArrayList<>();
    private final CharacterController c = new CharacterController();
    private final int hero = world.create();

    ControllerTest() {
        world.add(hero, new Transform());
        world.add(hero, new Feet());
        world.add(hero, c);
        world.addSystem(new CharacterControllerSystem(world, events, flat));
        events.onGlobal(Landed.class, seen::add);
    }

    private void steps(int count) {
        for (int i = 0; i < count; i++) {
            world.runPhase(Phase.FIXED, time);
            events.beginFrame();
            events.flush();
        }
    }

    private Vector3 at() {
        return world.get(hero, Transform.class).position;
    }

    @Test
    void itGathersSpeedAndStopsByItsAccelerations() {
        c.moveX = 3f;   // counts as 1
        steps(3);
        assertThat(c.velocity.x).isCloseTo(40f * 3 * STEP, within(0.001f));
        steps(10);
        assertThat(c.velocity.x).isCloseTo(5f, within(1e-4f));
        c.moveX = 0f;
        steps(3);
        assertThat(c.velocity.x).isCloseTo(5f - 50f * 3 * STEP, within(0.001f));
        steps(10);
        assertThat(c.velocity.x).isZero();
        c.acceleration = 0f;
        c.moveX = -0.5f;
        steps(1);
        assertThat(c.velocity.x).isEqualTo(-2.5f);
    }

    @Test
    void itTurnsTowardsItsWayOrWhereItShallFace() {
        c.moveX = 1f;
        steps(5);
        assertThat(c.yaw).as("720 degrees a second").isCloseTo(60f, within(0.1f));
        steps(10);
        assertThat(c.yaw).isEqualTo(90f);
        c.faceZ = -1f;
        c.turnSpeed = 0f;
        steps(1);
        assertThat(Math.abs(c.yaw)).isEqualTo(180f);
        c.faceZ = 0f;
        c.moveX = 0f;
        steps(60);
        assertThat(Math.abs(c.yaw)).as("standing it keeps its facing").isEqualTo(180f);
    }

    @Test
    void itFallsWithItsGravityAndSteersInTheAir() {
        at().set(0f, 20f, 0f);
        steps(1);   // looks for the ground
        assertThat(c.grounded).isFalse();
        steps(30);
        assertThat(c.velocity.y).isCloseTo(-12.5f, within(0.01f));
        assertThat(c.airTime).isCloseTo(31 * STEP, within(0.001f));
        c.moveX = 1f;
        steps(6);
        assertThat(c.velocity.x).isCloseTo(18f * 6 * STEP, within(0.001f));
        c.maxFall = 16f;
        steps(120);
        assertThat(c.grounded).isTrue();
        assertThat(seen).containsExactly(new Landed(hero, 16f));
    }

    @Test
    void writingAnUpwardSpeedLeavesTheGround() {
        steps(1);
        c.velocity.y = 5f;
        steps(1);
        assertThat(c.grounded).isFalse();
        assertThat(at().y).isGreaterThan(0f);
        steps(40);
        assertThat(c.grounded).isTrue();
        assertThat(seen).hasSize(1);
    }

    @Test
    void itWalksOffTheEdgeWithThePlatformsSpeed() {
        flat.carries = 3f;
        at().set(9f, 0f, 0f);
        c.moveX = 1f;
        steps(20);
        assertThat(c.grounded).isFalse();
        assertThat(c.platformVelocity.x).isEqualTo(3f);
        float x = at().x;
        steps(10);
        assertThat(at().x - x).isCloseTo(8f * 10 * STEP, within(0.01f));
    }

    @Test
    void aTurningPlatformTurnsItAndItsWay() {
        flat.turns = 1f;
        steps(45);
        assertThat(c.yaw).isCloseTo(45f, within(0.01f));
    }

    @Test
    void aWallTakesTheSpeedAgainstIt() {
        c.moveX = 0.6f;
        c.moveZ = 0.8f;
        steps(120);
        assertThat(at().z).isEqualTo(5f);
        assertThat(c.wall).isEqualTo(99);
        assertThat(c.velocity.z).isLessThan(0.7f);
    }

    @Test
    void anIntentSteersItAndTakenMotionPausesFalling() {
        Intent intent = world.add(hero, new Intent());
        intent.moveZ = 1f;
        intent.faceX = 1f;
        steps(20);
        assertThat(c.velocity.z).isEqualTo(5f);
        assertThat(c.yaw).isEqualTo(90f);
        at().set(0f, 3f, 0f);
        steps(1);
        float y = at().y;
        for (int i = 0; i < 10; i++) {
            c.takeMotion(0f, 0f, 0.1f, 0f);
            steps(1);
        }
        assertThat(at().y).isEqualTo(y);
        assertThat(at().x).as("forward is +X now").isCloseTo(1f, within(0.001f));
    }
}
