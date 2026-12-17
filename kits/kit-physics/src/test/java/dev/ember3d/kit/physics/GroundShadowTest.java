package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.kit.character.GroundShadowSystem;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.PathMover;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.render.GroundShadow;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/** The round shadow is where a character will land (F3-073, criterion 6). */
class GroundShadowTest {

    private static GroundShadow shadow(Ground g, int hero) {
        return g.world.add(hero, new GroundShadow());
    }

    private static Ground ground() {
        Ground g = new Ground();
        g.world.addSystem(new GroundShadowSystem(g.world, new PhysicsCharacters(g.physics)));
        return g;
    }

    @Test
    void itIsWhereAStraightFallEnds() {
        try (Ground g = ground()) {
            g.floor();
            g.box(RigidBody.Type.STATIC, 1f, 0.4f, 1f, 5f, 0.4f, 0f);
            int low = g.hero(0f, 4f, 0f);
            int high = g.hero(5.2f, 4f, 0.1f);
            GroundShadow a = shadow(g, low);
            GroundShadow b = shadow(g, high);
            g.seconds(0.1f);
            assertThat(a.onGround && b.onGround).isTrue();
            float ya = a.point.y;
            float yb = b.point.y;
            g.seconds(2f);
            assertThat(g.walker(low).grounded && g.walker(high).grounded).isTrue();
            assertThat(ya).isCloseTo(g.pos(low).y, within(0.02f));
            assertThat(yb).isCloseTo(g.pos(high).y, within(0.02f)).isCloseTo(0.8f, within(0.02f));
            assertThat(a.point.x).isCloseTo(0f, within(0.001f));
        }
    }

    @Test
    void itLiesOnASlopeInTheAirAndStanding() {
        try (Ground g = ground()) {
            g.floor();
            g.ramp(30f);
            int hero = g.hero(0f, 6f, 8f);
            GroundShadow s = shadow(g, hero);
            g.seconds(0.1f);
            float inAir = s.point.y;
            assertThat(s.normal.y).isCloseTo((float) Math.cos(Math.toRadians(30)), within(0.01f));
            g.seconds(2f);
            assertThat(g.walker(hero).grounded).isTrue();
            assertThat(s.normal.y).isCloseTo((float) Math.cos(Math.toRadians(30)), within(0.01f));
            assertThat(s.point.y).as("in the slope's plane, not at the capsule's lowest point")
                    .isCloseTo(inAir, within(0.02f));
        }
    }

    @Test
    void itRidesOnALift() {
        try (Ground g = ground()) {
            int lift = g.platform(0f, 0f, 0f, 0f, 4f, 0f);
            g.world.get(lift, PathMover.class).speed = 3f;
            int hero = g.hero(0.3f, 0.1f, 0f);
            GroundShadow s = shadow(g, hero);
            g.seconds(0.2f);
            for (int i = 0; i < 300; i++) {
                g.step();
                if (i == 120) {
                    g.walker(hero).velocity.y = 6f;   // a hop on the way
                }
                assertThat(s.onGround).as("step " + i).isTrue();
                // the platform moves after the characters, by at most a step
                assertThat(s.point.y).as("step " + i).isCloseTo(g.pos(lift).y + 0.1f, within(3f * Ground.STEP + 0.02f));
            }
        }
    }

    @Test
    void thereIsNoneOverAPitOrTooHighUp() {
        try (Ground g = ground()) {
            g.box(RigidBody.Type.STATIC, 2f, 0.5f, 2f, 0f, -0.5f, 0f);
            int over = g.hero(6f, 3f, 0f);
            int high = g.hero(0f, 9f, 0f);
            GroundShadow pit = shadow(g, over);
            GroundShadow up = shadow(g, high);
            g.seconds(0.1f);
            assertThat(pit.onGround).isFalse();
            assertThat(up.onGround).isFalse();
            g.seconds(0.6f);
            assertThat(g.walker(high).grounded).isFalse();
            assertThat(up.onGround).as("below maxHeight now").isTrue();
        }
    }

    @Test
    void nearAnEdgeItIsMadeSmallerAndAStepIsNoEdge() {
        try (Ground g = ground()) {
            g.box(RigidBody.Type.STATIC, 2f, 2f, 2f, 0f, -2f, 0f);
            g.box(RigidBody.Type.STATIC, 1f, 0.1f, 2f, -1f, 0.1f, 0f);   // a step of 20 cm on it
            int edge = g.hero(1.8f, 0.02f, 0f);
            int middle = g.hero(0.1f, 2f, 0f);
            GroundShadow small = shadow(g, edge);
            GroundShadow whole = shadow(g, middle);
            g.seconds(0.5f);
            assertThat(small.fit * small.radius).as("20 cm are left").isBetween(0.15f, 0.2f);
            assertThat(whole.fit).isEqualTo(1f);
        }
    }

    @Test
    void onlyTheCharactersOwnLayersCountAndAStepMakesNoGarbage() {
        try (Ground g = ground()) {
            g.floor();
            int ghost = g.box(RigidBody.Type.STATIC, 1f, 0.1f, 1f, 0f, 1f, 0f);
            g.world.get(ghost, RigidBody.class).layer = 3;
            int hero = g.hero(0f, 3f, 0f);
            g.world.get(hero, CapsuleBody.class).mask = ~(1 << 3);
            GroundShadow s = shadow(g, hero);
            g.seconds(0.1f);
            assertThat(s.point.y).as("the floor").isCloseTo(0f, within(0.01f));

            for (int i = 0; i < 20; i++) {
                shadow(g, g.hero(i - 10f, 2f, 5f));
            }
            CharacterMoves moves = new CharacterMoves(g);
            for (int i = 0; i < 600; i++) {
                moves.step();
            }
            com.sun.management.ThreadMXBean threads =
                    (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            long id = Thread.currentThread().getId();
            long least = Long.MAX_VALUE;
            for (int batch = 0; batch < 6; batch++) {
                long before = threads.getThreadAllocatedBytes(id);
                for (int i = 0; i < 200; i++) {
                    moves.step();
                }
                least = Math.min(least, threads.getThreadAllocatedBytes(id) - before);
            }
            assertThat(least).isZero();
        }
    }
}
