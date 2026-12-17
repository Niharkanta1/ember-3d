package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.Jump;
import dev.ember3d.kit.character.Jumped;
import dev.ember3d.kit.character.LedgeGrab;
import dev.ember3d.kit.character.LedgeGrabbed;
import dev.ember3d.kit.character.WallMoves;
import dev.ember3d.physics.RigidBody;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The abilities with the real physics, alone and together (F3-065, criteria 4, 8 and 10). */
class AbilitiesTogetherTest {

    /** Two walls with 2.5 m between them along Z; the one ahead ends at {@code top}. */
    private static void shaft(Ground g, float top) {
        g.floor();
        g.box(RigidBody.Type.STATIC, 3f, 20f, 0.5f, 0f, 20f, -1.75f);
        g.box(RigidBody.Type.STATIC, 3f, top / 2f, 2f, 0f, top / 2f, 3.25f);
    }

    /** Jumps from wall to wall, steering away from the one it was at. */
    private static void climb(Abler a, float seconds) {
        a.go(0f, 1f);
        a.press();
        a.until(() -> {
            if (!a.c.grounded && a.c.wall != World.NONE && a.c.velocity.y < 1f && Math.abs(a.c.wallNormal.z) > 0.9f) {
                a.go(0f, a.c.wallNormal.z);
                a.press();
            }
            return false;
        }, seconds);
    }

    @Test
    void aShaftIsClimbed() {
        for (int with = 0; with < 4; with++) {
            try (Ground g = new Ground()) {
                shaft(g, 30f);
                Abler a = new Abler(g, 0f, 0f, 0f);
                a.with(new WallMoves());
                a.with(new Jump()).airJumps = with & 1;
                if ((with & 2) != 0) {
                    a.with(new LedgeGrab());
                }
                climb(a, 5f);
                assertThat(a.at().y).as("with " + with).isGreaterThan(8f);
                assertThat(g.sent(Jumped.class)).extracting(Jumped::kind).contains(Jumped.Kind.GROUND,
                        Jumped.Kind.WALL);
            }
        }
    }

    @Test
    void itSlidesAlongARealWallWithoutShaking() {
        try (Ground g = new Ground()) {
            shaft(g, 40f);
            Abler a = new Abler(g, 0f, 35f, 0.5f);
            WallMoves walls = a.with(new WallMoves());
            a.go(0f, 1f);
            assertThat(a.until(() -> walls.sliding, 2f)).isTrue();
            g.seconds(0.2f);
            for (int i = 0; i < 300; i++) {
                float y = a.at().y;
                g.step();
                assertThat(walls.sliding).as("step " + i).isTrue();
                assertThat(y - a.at().y).as("step " + i).isCloseTo(2.5f / 60f, within(0.001f));
            }
        }
    }

    @Test
    void fromTheShaftOntoItsEdge() {
        try (Ground g = new Ground()) {
            shaft(g, 6f);
            Abler a = new Abler(g, 0f, 0f, 0f);
            a.with(new WallMoves());
            a.with(new Jump()).airJumps = 1;
            LedgeGrab ledge = a.with(new LedgeGrab());
            a.go(0f, 1f);
            a.press();
            assertThat(a.until(() -> {
                if (!ledge.hanging && !a.c.grounded && a.c.wall != World.NONE && a.c.velocity.y < 1f
                        && a.at().y < 4.6f) {
                    a.go(0f, a.c.wallNormal.z);
                    a.press();
                }
                return ledge.hanging || a.c.grounded && a.at().y > 5f;
            }, 10f)).isTrue();
            assertThat(ledge.hanging).isTrue();
            a.press();
            g.seconds(0.8f);
            assertThat(a.at().y).isCloseTo(6f, within(0.01f));
            assertThat(a.c.grounded).isTrue();
        }
    }

    @Test
    void eachWorksAlone() {
        try (Ground g = new Ground()) {
            shaft(g, 6f);
            Abler wall = new Abler(g, 0f, 5f, 0.8f);
            wall.with(new WallMoves());
            wall.go(0f, 1f);
            Abler ledge = new Abler(g, 1.5f, 4.7f, 0.8f);
            ledge.with(new LedgeGrab());
            ledge.go(0f, 1f);
            Abler plain = new Abler(g, -1.5f, 0f, 0f);
            plain.press();
            g.seconds(0.4f);
            assertThat(g.world.get(wall.entity, WallMoves.class).sliding).isTrue();
            assertThat(g.world.get(ledge.entity, LedgeGrab.class).hanging).isTrue();
            assertThat(plain.at().y).isCloseTo(0f, within(0.01f));
            wall.press();
            g.seconds(0.1f);
            assertThat(wall.c.velocity.y).isGreaterThan(3f);
            assertThat(g.sent(LedgeGrabbed.class)).hasSize(1);
            assertThat(g.sent(Jumped.class)).containsExactly(new Jumped(wall.entity, Jumped.Kind.WALL));
        }
    }

    @ParameterizedTest
    @CsvSource({"4, 35", "8, 35", "8, 44"})
    void itJumpsWhileItRunsUpASlope(float speed, float slope) {
        try (Ground g = new Ground()) {
            g.floor();
            g.ramp(slope);
            Abler a = new Abler(g, 0f, 0f, 2f);
            a.with(new Jump()).height = 1.6f;
            a.c.speed = speed;
            a.go(0f, 1f);
            assertThat(a.until(() -> a.at().y > 1f, 2f)).isTrue();
            float y = a.at().y;
            a.press();
            g.step();
            assertThat(a.c.grounded).isFalse();
            a.until(() -> a.c.velocity.y <= 0f, 1f);
            assertThat(a.at().y - y).isGreaterThan(1.5f);
        }
    }

    @Test
    void aStepAllocatesNothing() {
        try (Ground g = new Ground()) {
            shaft(g, 40f);
            int board = g.box(RigidBody.Type.STATIC, 1f, 0.1f, 1f, 2f, 1.5f, 0f);
            g.world.get(board, RigidBody.class).oneWay = true;
            for (int i = 0; i < 3; i++) {   // one hangs, two slide
                Abler a = new Abler(g, i - 1f, i == 0 ? 38.7f : 37f, 0.8f);
                a.with(new Jump());
                a.with(new WallMoves()).slideSpeed = 0.1f;
                if (i == 0) {
                    a.with(new LedgeGrab());
                }
                a.go(0f, 1f);
            }
            CharacterMoves moves = new CharacterMoves(g);
            for (int i = 0; i < 3000; i++) {
                moves.step();
            }
            com.sun.management.ThreadMXBean threads =
                    (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            long id = Thread.currentThread().getId();
            threads.getThreadAllocatedBytes(id);
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 1000; i++) {
                moves.step();
            }
            assertThat(threads.getThreadAllocatedBytes(id) - before).as("bytes in 1000 steps").isLessThan(1000);
        }
    }
}
