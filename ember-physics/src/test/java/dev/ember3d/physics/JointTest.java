package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.sun.management.ThreadMXBean;
import dev.ember3d.ecs.Transform;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/** Joints hold, stop and let go (F3-063, acceptance 1, 2, 5 and 6). */
class JointTest {

    /** What the demo's blast gives a door of 80 kg beside it: 12 m/s. */
    private static final float BLAST = 960f;

    /** A door of 1 x 2 x 0.1 m with its hinge at the left edge, held to the world, without gravity. */
    static int door(Scene scene, float x) {
        RigidBody body = Scene.box(RigidBody.Type.DYNAMIC, 0.5f, 1f, 0.05f);
        body.mass = 80f;
        int door = scene.add(body, x, 1f, 0f);
        Joint joint = scene.world.add(door, new Joint());
        joint.anchor.set(-0.5f, 0f, 0f);
        joint.min = -90f;
        joint.max = 90f;
        return door;
    }

    private static Joint joint(Scene scene, int entity, Joint.Type type) {
        Joint joint = scene.world.add(entity, new Joint());
        joint.type = type;
        return joint;
    }

    @Test
    void aHingeTurnsAroundItsAxisOnly() {
        try (Scene scene = new Scene()) {
            int door = door(scene, 0f);
            scene.steps(1);
            scene.physics.addImpulseAt(door, 0f, 0f, -BLAST, 0f, 1.5f, 0f);
            float most = 0f;
            int over = 0;
            for (int i = 0; i < 120; i++) {
                scene.steps(1);
                float angle = scene.physics.getJointPosition(door);
                most = Math.max(most, angle);
                over += angle > 92f ? 1 : 0;
                Transform t = scene.at(door);
                assertThat(t.getUp(new Vector3()).y).isGreaterThan((float) Math.cos(Math.toRadians(2)));
                Vector3 edge = t.rotation.transform(new Vector3(-0.5f, 0f, 0f)).add(t.position);
                assertThat(edge.dst(-0.5f, 1f, 0f)).isLessThan(0.05f);
                float yaw = (float) Math.toDegrees(Math.atan2(-t.rotation.transform(new Vector3(1f, 0f, 0f)).z,
                        t.rotation.transform(new Vector3(1f, 0f, 0f)).x));
                assertThat(Math.abs(yaw - angle)).as("the position is the real angle").isLessThan(1f);
            }
            assertThat(most).as("opens to its limit").isGreaterThan(80f);
            // The library notices a limit when it is passed; at 1000 degrees a second that is a step too late.
            assertThat(most).isLessThan(100f);
            assertThat(over).as("steps beyond the limit").isLessThan(4);
        }
    }

    @Test
    void aSliderSlidesAlongItsAxisOnly() {
        try (Scene scene = new Scene()) {
            int drawer = scene.add(Scene.crate(), 0f, 1f, 0f);
            scene.at(drawer).setRotation(90f, 0f, 0f);   // its X now points along the world's -Z
            Joint joint = joint(scene, drawer, Joint.Type.SLIDER);
            joint.axis.set(1f, 0f, 0f);
            joint.min = -0.2f;
            joint.max = 0.5f;
            scene.steps(1);
            scene.physics.setVelocity(drawer, 0.5f, 0.5f, -2f);
            scene.seconds(1f);

            assertThat(scene.physics.getJointPosition(drawer)).isCloseTo(0.5f, within(0.05f));
            assertThat(scene.at(drawer).position.dst(0f, 1f, -0.5f)).isLessThan(0.05f);
            scene.physics.setVelocity(drawer, 0f, 0f, 3f);
            scene.seconds(1f);
            assertThat(scene.physics.getJointPosition(drawer)).isCloseTo(-0.2f, within(0.05f));
        }
    }

    @Test
    void aFixedJointMovesTwoAsOne() {
        try (Scene scene = new Scene()) {
            int a = scene.add(Scene.crate(), 0f, 5f, 0f);
            int b = scene.add(Scene.crate(), 1f, 5.2f, 0f);
            scene.at(b).setRotation(30f, 10f, 0f);
            joint(scene, b, Joint.Type.FIXED).other = scene.world.ref(a);
            scene.steps(1);
            Vector3 offset = scene.at(a).rotation.cpy().conjugate()
                    .transform(new Vector3(scene.at(b).position).sub(scene.at(a).position));
            scene.physics.setSpin(a, 2f, 1f, 3f);
            for (int i = 0; i < 60; i++) {
                scene.steps(1);
                Vector3 now = scene.at(a).rotation.cpy().conjugate()
                        .transform(new Vector3(scene.at(b).position).sub(scene.at(a).position));
                assertThat(now.dst(offset)).isLessThan(0.05f);
            }
            assertThat(scene.physics.getJointPosition(b)).isZero();
            assertThat(scene.at(b).position.y).as("falls").isLessThan(2f);
        }
    }

    @Test
    void aRopeHoldsAndARodKeepsItsLength() {
        try (Scene scene = new Scene()) {
            int ball = scene.add(Scene.ball(0.2f), 0f, 5f, 0f);
            Joint rope = joint(scene, ball, Joint.Type.DISTANCE);
            rope.max = 2f;
            int lamp = scene.add(Scene.ball(0.2f), 5f, 5f, 0f);
            joint(scene, lamp, Joint.Type.DISTANCE).toAnchor.set(1f, 1f, 0f);
            scene.steps(1);
            float length = scene.physics.getJointPosition(lamp);
            assertThat(length).isCloseTo((float) Math.sqrt(2), within(0.01f));
            int over = 0;
            for (int i = 0; i < 300; i++) {
                scene.steps(1);
                assertThat(scene.physics.getJointPosition(ball)).isLessThan(2.12f);
                over += scene.physics.getJointPosition(ball) > 2.05f ? 1 : 0;
                assertThat(scene.physics.getJointPosition(lamp)).isCloseTo(length, within(0.05f));
            }
            assertThat(over).as("steps in which the fall of 2 m stretches it").isLessThan(5);
            assertThat(scene.at(ball).position.y).isCloseTo(3f, within(0.07f));
        }
    }

    @Test
    void aDoorStopsSleepsAndWithASpringCloses() {
        try (Scene scene = new Scene()) {
            int door = door(scene, 0f);
            int closing = door(scene, 10f);
            scene.world.get(closing, Joint.class).spring = 0.5f;
            for (int d : new int[] {door, closing}) {
                int ball = scene.add(Scene.ball(0.2f), scene.at(d).position.x + 0.3f, 1f, -2f);
                RigidBody b = scene.world.get(ball, RigidBody.class);
                b.gravityScale = 0f;
                b.startVelocity.set(0f, 0f, 12f);
            }
            float most = 0f;
            for (int i = 0; i < 60; i++) {
                scene.steps(1);
                most = Math.max(most, Math.abs(scene.physics.getJointPosition(closing)));
            }
            assertThat(most).as("opened").isGreaterThan(10f);
            scene.seconds(9f);

            assertThat(scene.physics.isAwake(door)).isFalse();
            assertThat(Math.abs(scene.physics.getJointPosition(door))).isBetween(10f, 92f);
            assertThat(scene.physics.isAwake(closing)).isFalse();
            assertThat(scene.physics.getJointPosition(closing)).isCloseTo(0f, within(1f));
        }
    }

    @Test
    void frictionStopsADoor() {
        try (Scene scene = new Scene()) {
            int door = door(scene, 0f);
            scene.world.get(door, Joint.class).friction = 40f;
            scene.steps(1);
            scene.physics.setSpin(door, 0f, 90f, 0f);
            scene.physics.setVelocity(door, 0f, 0f, -0.785f);
            scene.seconds(2f);
            assertThat(scene.physics.getJointPosition(door)).as("33 J at 40 Nm are 47 degrees").isBetween(38f, 55f);
            assertThat(scene.physics.isAwake(door)).isFalse();
        }
    }

    @Test
    void aHeldDoorClosesWhenTheCrateIsTakenAway() {
        try (Scene scene = new Scene()) {
            int door = door(scene, 0f);
            scene.world.get(door, Joint.class).spring = 0.5f;
            scene.steps(1);
            scene.at(door).setRotation(60f, 0f, 0f);
            scene.at(door).position.set(-0.5f + 0.25f, 1f, -0.433f);
            RigidBody block = Scene.box(RigidBody.Type.STATIC, 0.2f, 1f, 0.2f);
            int wedge = scene.add(block, 0.22f, 1f, -0.45f);
            scene.seconds(6f);
            assertThat(scene.physics.getJointPosition(door)).isGreaterThan(20f);
            assertThat(scene.physics.isAwake(door)).as("sleeps while held").isFalse();

            scene.world.destroy(wedge);
            scene.seconds(8f);
            assertThat(scene.physics.getJointPosition(door)).isCloseTo(0f, within(1f));
        }
    }

    @Test
    void joinedBodiesPassThroughEachOtherAndMeetAllOthers() {
        try (Scene scene = new Scene()) {
            scene.floor();
            int[] low = new int[2];
            int[] high = new int[2];
            for (int i = 0; i < 2; i++) {
                low[i] = scene.add(Scene.crate(), i * 3f, 0.3f, 0f);
                high[i] = scene.add(Scene.crate(), i * 3f, 1.2f, 0f);
                Joint slide = joint(scene, high[i], Joint.Type.SLIDER);
                slide.other = scene.world.ref(low[i]);
                slide.collide = i == 1;
            }
            scene.seconds(2f);
            assertThat(scene.at(high[0]).position.y).as("in the other one, on the floor")
                    .isCloseTo(0.3f, within(0.05f));
            assertThat(scene.at(high[1]).position.y).as("on the other one").isCloseTo(0.9f, within(0.05f));

            int plain = scene.add(Scene.crate(), 0f, 2f, 0f);
            int joined = scene.add(Scene.crate(), 0f, 3f, 0f);
            int partner = scene.add(Scene.crate(), 1f, 3f, 0f);
            scene.world.get(partner, RigidBody.class).mass = 0.5f;
            joint(scene, joined, Joint.Type.FIXED).other = scene.world.ref(partner);
            scene.seconds(2f);
            assertThat(scene.at(plain).position.y).as("one without joints lies on it").isGreaterThan(0.8f);
            assertThat(scene.at(joined).position.y).as("one with another joint too").isGreaterThan(1.3f);

            scene.world.remove(high[0], Joint.class);
            scene.seconds(1f);
            float apart = scene.at(high[0]).position.dst(scene.at(low[0]).position);
            assertThat(apart).as("they push each other out again").isGreaterThan(0.4f);
        }
    }

    @Test
    void theTableOfPairsGrows() {
        PhysicsConfig config = new PhysicsConfig();
        config.maxMovingBodies = 1000;
        try (Scene scene = new Scene(config)) {
            int[] high = new int[700];
            for (int i = 0; i < high.length; i++) {
                int low = scene.add(Scene.box(RigidBody.Type.STATIC, 0.3f, 0.3f, 0.3f), i % 30 * 2f, 0f, i / 30 * 2f);
                high[i] = scene.add(Scene.crate(), i % 30 * 2f, 0.3f, i / 30 * 2f);
                Joint slide = joint(scene, high[i], Joint.Type.SLIDER);
                slide.other = scene.world.ref(low);
                slide.min = -1f;
                slide.max = 0.1f;
            }
            scene.seconds(1f);
            for (int i = 0; i < high.length; i++) {
                assertThat(scene.at(high[i]).position.y).as("crate " + i + " does not lie on its block").isLessThan(0f);
            }
        }
    }

    @Test
    void aJointEndsWithItsComponentItsEntityOrABody() {
        try (Scene scene = new Scene()) {
            int[] lamps = new int[4];
            int[] hooks = new int[4];
            for (int i = 0; i < 4; i++) {
                hooks[i] = scene.add(Scene.box(RigidBody.Type.STATIC, 0.1f, 0.1f, 0.1f), i * 2f, 3f, 0f);
                lamps[i] = scene.add(Scene.ball(0.2f), i * 2f, 2f, 0f);
                joint(scene, lamps[i], Joint.Type.DISTANCE).other = scene.world.ref(hooks[i]);
            }
            scene.seconds(4f);
            assertThat(scene.physics.awakeCount()).as("all hang and sleep").isZero();

            scene.world.remove(lamps[0], Joint.class);
            scene.world.destroy(hooks[1]);
            scene.world.remove(hooks[2], RigidBody.class);
            scene.seconds(0.5f);
            for (int i = 0; i < 3; i++) {
                assertThat(scene.at(lamps[i]).position.y).as("lamp " + i + " falls").isLessThan(1.5f);
            }
            assertThat(scene.at(lamps[3]).position.y).isCloseTo(2f, within(0.02f));
            assertThatThrownBy(() -> scene.physics.getJointPosition(lamps[0])).hasMessageContaining("has no Joint");
            assertThatThrownBy(() -> scene.physics.getJointPosition(lamps[1])).hasMessageContaining("is gone");
            scene.world.destroy(lamps[3]);
            scene.steps(1);
            assertThat(scene.physics.awakeCount()).isEqualTo(3);
        }
    }

    @Test
    void refreshKeepsTheStart() {
        try (Scene scene = new Scene()) {
            int door = door(scene, 0f);
            scene.steps(1);
            scene.physics.addImpulseAt(door, 0f, 0f, -60f, 0.4f, 1f, 0f);
            while (scene.physics.getJointPosition(door) < 40f) {
                scene.steps(1);
            }
            float before = scene.physics.getJointPosition(door);

            scene.world.get(door, RigidBody.class).mass = 40f;
            scene.world.get(door, Joint.class).max = 70f;
            scene.physics.refresh(door);

            assertThat(scene.physics.getMass(door)).isEqualTo(40f);
            assertThat(scene.physics.getJointPosition(door)).isCloseTo(before, within(0.5f));
            scene.physics.addImpulseAt(door, 0f, 0f, -100f, 0.2f, 1f, -0.4f);
            float most = 0f;
            for (int i = 0; i < 120; i++) {
                scene.steps(1);
                most = Math.max(most, scene.physics.getJointPosition(door));
            }
            assertThat(most).isBetween(65f, 73f);

            scene.world.add(door, Scene.box(RigidBody.Type.DYNAMIC, 0.5f, 1f, 0.05f));   // another body component
            scene.steps(1);
            assertThat(scene.physics.getJointPosition(door)).as("still from the start").isBetween(-92f, 72f);
            Transform t = scene.at(door);
            assertThat(t.rotation.transform(new Vector3(-0.5f, 0f, 0f)).add(t.position).dst(-0.5f, 1f, 0f))
                    .isLessThan(0.05f);
        }
    }

    @Test
    void aDoorOnAMovingPlatformGoesAlong() {
        try (Scene scene = new Scene()) {
            int platform = scene.add(Scene.box(RigidBody.Type.KINEMATIC, 2f, 0.1f, 2f), 0f, -0.2f, 0f);
            int door = door(scene, 0f);
            scene.world.get(door, Joint.class).other = scene.world.ref(platform);
            scene.seconds(3f);
            assertThat(scene.physics.isAwake(door)).isFalse();
            for (int i = 0; i < 120; i++) {
                scene.at(platform).position.x += 1f / 60f;
                scene.steps(1);
            }
            Transform t = scene.at(door);
            float edge = t.rotation.transform(new Vector3(-0.5f, 0f, 0f)).add(t.position).x;
            assertThat(edge).isCloseTo(1.5f, within(0.05f));
        }
    }

    @Test
    void steppingJointsAllocatesNothing() {
        try (Scene scene = new Scene()) {
            int[] doors = new int[50];
            for (int i = 0; i < doors.length; i++) {
                doors[i] = door(scene, i * 3f);
                Joint joint = scene.world.get(doors[i], Joint.class);
                joint.spring = 0.5f;
                joint.damping = 0f;
            }
            scene.steps(1);
            for (int door : doors) {
                scene.physics.setSpin(door, 0f, 90f, 0f);
            }
            ThreadMXBean thread = (ThreadMXBean) ManagementFactory.getThreadMXBean();
            long id = Thread.currentThread().getId();
            long least = Long.MAX_VALUE;
            for (int round = 0; round < 30; round++) {
                long start = thread.getThreadAllocatedBytes(id);
                for (int i = 0; i < 10; i++) {
                    scene.physics.step(Scene.STEP);
                    scene.physics.getJointPosition(doors[0]);
                }
                least = Math.min(least, thread.getThreadAllocatedBytes(id) - start);
            }
            assertThat(scene.physics.awakeCount()).isEqualTo(50);
            assertThat(least).as("bytes in 10 steps").isLessThan(100L);
        }
    }
}
