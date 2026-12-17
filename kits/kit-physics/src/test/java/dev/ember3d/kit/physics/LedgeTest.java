package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.Jump;
import dev.ember3d.kit.character.Jumped;
import dev.ember3d.kit.character.Landed;
import dev.ember3d.kit.character.LedgeGrab;
import dev.ember3d.kit.character.LedgeGrabbed;
import dev.ember3d.physics.PathMover;
import dev.ember3d.physics.RigidBody;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Catching ledges, hanging on them and climbing up (F3-065, criteria 5 and 6). */
class LedgeTest {

    private static final float HANG = 1.45f;

    /** A block whose front is at z = 1.5 and whose top is at {@code top}. */
    private static int block(Ground g, float top) {
        return g.box(RigidBody.Type.STATIC, 2f, 2f, 1f, 0f, top - 2f, 2.5f);
    }

    /** A character that falls beside the block while it moves towards it. */
    private static Abler falling(Ground g, float top) {
        Abler a = new Abler(g, 0f, top - HANG + 0.2f, 1f);   // the hands are a little above the edge
        a.with(new Jump());
        a.with(new LedgeGrab());
        return a.go(0f, 1f);
    }

    private static LedgeGrab ledge(Abler a) {
        return a.g.world.get(a.entity, LedgeGrab.class);
    }

    @ParameterizedTest
    @ValueSource(floats = {1f, 1.5f, 2f})
    void itCatchesALedgeAboveItsLastFoothold(float top) {
        try (Ground g = new Ground()) {
            g.box(RigidBody.Type.STATIC, 2f, 0.5f, 1f, 0f, -0.5f, -1.5f);   // ends at z = -0.5: two metres of nothing
            block(g, top);
            Abler a = new Abler(g, 0f, 0f, -1.6f);
            a.with(new Jump());
            a.with(new LedgeGrab());
            a.go(0f, 1f);
            assertThat(a.until(() -> a.at().z > -0.7f, 2f)).isTrue();
            a.press();
            assertThat(a.until(() -> ledge(a).hanging || a.c.grounded && a.at().z > 1f, 2f)).isTrue();
            if (ledge(a).hanging) {
                a.press();
            } else {
                assertThat(top).as("only a low one is jumped onto").isLessThan(1.6f);
            }
            a.go(0f, 0f);
            g.seconds(0.8f);
            assertThat(a.c.grounded).isTrue();
            assertThat(a.at().y).isCloseTo(top, within(0.03f));
        }
    }

    @Test
    void itHangsAsLongAsItWantsClimbsAndStands() {
        try (Ground g = new Ground()) {
            int block = block(g, 5f);
            Abler a = falling(g, 5f);
            assertThat(a.until(() -> ledge(a).hanging, 1f)).isTrue();
            assertThat(g.sent(LedgeGrabbed.class)).containsExactly(new LedgeGrabbed(a.entity, block));
            g.seconds(0.2f);
            assertThat(a.at()).matches(p -> p.epsilonEquals(new Vector3(0f, 5f - HANG, 1.5f - 0.35f - 0.03f), 0.02f));
            assertThat(a.c.yaw).as("it looks at the wall").isCloseTo(0f, within(0.1f));
            Vector3 at = new Vector3(a.at());
            g.seconds(20f);   // the stick is still held since it caught it
            assertThat(a.at().dst(at)).isLessThan(0.001f);
            a.go(0f, 0f);
            g.seconds(20f);
            assertThat(a.at().dst(at)).isLessThan(0.001f);
            a.go(0f, 1f);
            g.step();
            a.go(0f, 0f);
            assertThat(ledge(a).climbing).isTrue();
            g.seconds(0.25f);
            assertThat(ledge(a).progress).isBetween(0.45f, 0.6f);
            g.seconds(0.3f);
            assertThat(ledge(a).climbing || ledge(a).hanging).isFalse();
            assertThat(a.c.grounded).isTrue();
            assertThat(a.at().y).isCloseTo(5f, within(0.01f));
            assertThat(a.at().z).isGreaterThan(1.6f);
            assertThat(g.sent(Landed.class)).as("climbing is no landing").isEmpty();
            assertThat(g.sent(LedgeGrabbed.class)).hasSize(1);
            assertThat(g.sent(Jumped.class)).isEmpty();
        }
    }

    @Test
    void jumpClimbsTooAndBackLetsGo() {
        try (Ground g = new Ground()) {
            block(g, 20f);
            Abler a = falling(g, 20f);
            assertThat(a.until(() -> ledge(a).hanging, 1f)).isTrue();
            g.seconds(0.5f);
            a.go(0f, -1f);
            g.step();
            assertThat(ledge(a).hanging).isFalse();
            a.go(0f, 1f);
            g.seconds(1f);
            assertThat(a.at().y).as("it falls and does not catch the same edge again").isLessThan(15f);

            Abler b = falling(g, 20f);
            assertThat(b.until(() -> ledge(b).hanging, 1f)).isTrue();
            b.press();
            b.go(0f, 0f);
            g.seconds(0.7f);
            assertThat(b.c.grounded).isTrue();
            assertThat(b.at().y).isCloseTo(20f, within(0.01f));
            assertThat(g.sent(Jumped.class)).as("it climbs, it does not jump").isEmpty();
        }
    }

    @Test
    void itDropsAndJumpsOff() {
        try (Ground g = new Ground()) {
            block(g, 20f);
            Abler a = falling(g, 20f);
            assertThat(a.until(() -> ledge(a).hanging, 1f)).isTrue();
            g.seconds(0.3f);
            a.drop();
            g.step();
            assertThat(ledge(a).hanging).isFalse();
            a.press();
            g.step();
            assertThat(g.sent(Jumped.class)).as("after a drop there is no jump").isEmpty();
            g.seconds(0.5f);

            Abler b = falling(g, 20f);
            assertThat(b.until(() -> ledge(b).hanging, 1f)).isTrue();
            g.seconds(0.3f);
            float y = b.at().y;
            b.go(0f, -1f);
            b.press();
            g.step();
            assertThat(g.sent(Jumped.class)).containsExactly(new Jumped(b.entity, Jumped.Kind.LEDGE));
            b.until(() -> b.c.velocity.y <= 0f, 1f);
            assertThat(b.at().y - y).isCloseTo(1.6f, within(0.02f));
            assertThat(b.at().z).isLessThan(1f);
        }
    }

    @Test
    void itDoesNotCatchWhereItCannotStand() {
        try (Ground g = new Ground()) {
            block(g, 5f);
            g.box(RigidBody.Type.STATIC, 2f, 0.5f, 1f, 0f, 6.6f, 2.5f);   // 1.1 m of room above the top
            Abler a = falling(g, 5f);
            g.seconds(1f);
            assertThat(g.sent(LedgeGrabbed.class)).isEmpty();
            assertThat(a.at().y).isLessThan(0f);
        }
    }

    @Test
    void itDoesNotCatchASteepTopOrAWallThatGoesOn() {
        try (Ground g = new Ground()) {
            int steep = g.box(RigidBody.Type.STATIC, 2f, 2f, 2f, 0f, 3f, 3.5f);
            g.at(steep).setRotation(0f, 60f, 0f);
            falling(g, 5f);
            g.box(RigidBody.Type.STATIC, 2f, 20f, 1f, 10f, 0f, 2.5f);
            Abler b = falling(g, 5f);
            g.at(b.entity).teleport(10f, 5f, 1f);
            g.seconds(1.5f);
            assertThat(g.sent(LedgeGrabbed.class)).isEmpty();
        }
    }

    @Test
    void itDoesNotCatchWhenItMovesAwayOrAlong() {
        try (Ground g = new Ground()) {
            block(g, 5f);
            falling(g, 5f).go(0f, -1f);
            falling(g, 5f).go(1f, 0f);
            falling(g, 5f).go(0f, 0f);
            g.seconds(1f);
            assertThat(g.sent(LedgeGrabbed.class)).isEmpty();
        }
    }

    @Test
    void itCatchesALedgeThatLeansALittle() {
        try (Ground g = new Ground()) {
            for (int way = -1; way <= 1; way += 2) {
                int block = block(g, 5f);
                g.at(block).setRotation(0f, 15f * way, 0f);
                Vector3 edge = g.at(block).rotation.transform(new Vector3(0f, 2f, -1f)).add(g.pos(block));
                Abler a = new Abler(g, 0f, edge.y - HANG + 0.2f, edge.z - 0.9f);
                a.with(new LedgeGrab());
                a.go(0f, 1f);
                assertThat(a.until(() -> ledge(a).hanging, 2f)).as("way " + way).isTrue();
                a.press();
                a.go(0f, 0f);
                g.seconds(1f);
                assertThat(a.c.grounded).isTrue();
                assertThat(a.c.ground).isEqualTo(block);
                g.world.destroy(a.entity);
                g.world.destroy(block);
                g.step();
            }
        }
    }

    @Test
    void itHangsOnAPlatformThatMovesStartsAndStops() {
        try (Ground g = new Ground()) {
            for (float[] by : new float[][] {{6f, 0f, 0f}, {0f, 5f, 0f}, {3f, 3f, 3f}}) {
                int platform = g.box(RigidBody.Type.KINEMATIC, 1.5f, 0.3f, 1f, 0f, 4.7f, 2.5f);
                PathMover mover = g.world.add(platform, new PathMover());
                mover.by.set(by[0], by[1], by[2]);
                mover.speed = 4f;
                mover.running = false;
                Abler a = falling(g, 5f);
                assertThat(a.until(() -> ledge(a).hanging, 1f)).isTrue();
                g.seconds(0.3f);
                mover.running = true;
                Vector3 place = new Vector3(a.at()).sub(g.pos(platform));
                for (int i = 0; i < 900; i++) {
                    g.step();
                    assertThat(ledge(a).hanging).as("step " + i).isTrue();
                    assertThat(new Vector3(a.at()).sub(g.pos(platform)).dst(place)).as("step " + i + " by "
                            + g.pos(platform)).isLessThan(0.02f);
                }
                a.press();
                a.go(0f, 0f);
                g.seconds(0.7f);
                assertThat(a.c.ground).as("after a climb by " + mover.by + ": " + a.at() + " on " + g.pos(platform))
                        .isEqualTo(platform);
                assertThat(a.c.grounded).isTrue();
                g.world.destroy(a.entity);
                g.world.destroy(platform);
                g.step();
            }
        }
    }

    @Test
    void twoHangOnAWheelAndTurnWithIt() {
        try (Ground g = new Ground()) {
            int wheel = g.box(RigidBody.Type.KINEMATIC, 2f, 0.3f, 2f, 0f, 4.7f, 3.5f);
            Abler a = falling(g, 5f);
            Abler b = falling(g, 5f);
            g.at(b.entity).teleport(1f, 5.2f - HANG, 1f);
            assertThat(a.until(() -> ledge(a).hanging && ledge(b).hanging, 1f)).isTrue();
            a.go(0f, 0f);
            b.go(0f, 0f);
            g.seconds(0.3f);
            g.world.add(wheel, new PathMover()).spin.set(0f, 45f, 0f);
            for (int i = 0; i < 900; i++) {
                g.step();
                for (Abler each : new Abler[] {a, b}) {
                    Vector3 place = new Vector3(each.at()).sub(g.pos(wheel));
                    g.at(wheel).rotation.cpy().conjugate().transform(place);
                    assertThat(place.dst(each == a ? 0f : 1f, 0.3f - HANG, -2.38f)).as("step " + i + " " + place).isLessThan(0.02f);
                }
            }
            float facing = Math.abs(a.c.yaw - g.at(wheel).rotation.getYaw()) % 360f;
            assertThat(Math.min(facing, 360f - facing)).isLessThan(2f);
        }
    }

    @Test
    void whenTheLedgeGoesItFalls() {
        try (Ground g = new Ground()) {
            int block = block(g, 5f);
            Abler a = falling(g, 5f);
            assertThat(a.until(() -> ledge(a).hanging, 1f)).isTrue();
            g.world.destroy(block);
            g.step();
            g.step();
            assertThat(ledge(a).hanging).isFalse();
            g.seconds(1f);
            assertThat(a.at().y).isLessThan(0f);
            assertThat(a.c.ground).isEqualTo(World.NONE);
        }
    }
}
