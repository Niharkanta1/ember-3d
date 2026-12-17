package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.kit.character.Jump;
import dev.ember3d.physics.PathMover;
import dev.ember3d.physics.RigidBody;
import org.junit.jupiter.api.Test;

/** Boards that characters pass from below, stand on and drop through (F3-065, criterion 7). */
class OneWayTest {

    private static int board(Ground g, RigidBody.Type type, float x, float top) {
        int board = g.box(type, 1.5f, 0.1f, 1.5f, x, top - 0.1f, 0f);
        g.world.get(board, RigidBody.class).oneWay = true;
        return board;
    }

    private static Abler jumper(Ground g, float x, float y) {
        Abler a = new Abler(g, x, y, 0f);
        a.with(new Jump()).height = 2.5f;
        return a;
    }

    @Test
    void itPassesFromBelowStandsOnTopAndDropsThrough() {
        try (Ground g = new Ground()) {
            g.floor();
            int low = board(g, RigidBody.Type.STATIC, 0f, 2f);
            int high = board(g, RigidBody.Type.STATIC, 0f, 4f);
            Abler a = jumper(g, 0f, 0f);
            g.seconds(0.1f);
            a.press();
            g.step();
            float top = 0f;
            while (a.c.velocity.y > 0f) {
                g.step();
                top = Math.max(top, a.at().y);
            }
            assertThat(top).as("the board takes nothing").isCloseTo(2.5f, within(0.02f));
            g.seconds(0.5f);
            assertThat(a.c.ground).isEqualTo(low);
            assertThat(a.at().y).isCloseTo(2f, within(0.01f));
            a.press();
            g.seconds(1.2f);
            assertThat(a.c.ground).isEqualTo(high);
            g.seconds(30f);
            assertThat(a.at().y).as("it stays there").isCloseTo(4f, within(0.01f));
            a.drop();
            g.seconds(0.7f);
            assertThat(a.c.ground).as("one at a time").isEqualTo(low);
            a.drop();
            g.seconds(0.7f);
            assertThat(a.at().y).isCloseTo(0f, within(0.01f));
            a.drop();
            g.seconds(0.2f);
            assertThat(a.at().y).as("the floor is none").isCloseTo(0f, within(0.01f));
        }
    }

    @Test
    void itFallsThroughNoneAtItsFastest() {
        try (Ground g = new Ground()) {
            int board = board(g, RigidBody.Type.STATIC, 0f, 2f);
            for (int i = 0; i < 40; i++) {
                Abler a = jumper(g, 0f, 20f + 0.021f * i);
                a.c.maxFall = 40f;
                g.seconds(1.5f);
                assertThat(a.c.ground).as("from " + i).isEqualTo(board);
                assertThat(a.at().y).isCloseTo(2f, within(0.01f));
                g.world.destroy(a.entity);
            }
        }
    }

    @Test
    void itWalksBehindAndAcrossItWithoutATouch() {
        try (Ground g = new Ground()) {
            g.floor();
            board(g, RigidBody.Type.STATIC, 3f, 1f);
            Abler a = jumper(g, 0f, 0f).go(1f, 0f);
            g.seconds(1.5f);
            assertThat(a.at().x).isGreaterThan(6.8f);
            assertThat(a.at().y).isCloseTo(0f, within(0.01f));
        }
    }

    @Test
    void itRidesOneThatMovesAndCanJumpOnAndOff() {
        try (Ground g = new Ground()) {
            g.floor();
            for (float speed : new float[] {2f, 5f}) {
                int lift = board(g, RigidBody.Type.KINEMATIC, 0f, 0.5f);
                PathMover mover = g.world.add(lift, new PathMover());
                mover.by.set(1f, 6f, 0f);
                mover.speed = speed;
                Abler a = jumper(g, 0f, 0.5f);
                for (int i = 0; i < 900; i++) {
                    g.step();
                    assertThat(a.c.ground).as(speed + " m/s, step " + i).isEqualTo(lift);
                    assertThat(a.at().y - g.pos(lift).y).as("step " + i).isCloseTo(0.1f, within(0.02f));
                }
                for (int i = 0; i < 10; i++) {   // jumps at any place of its way and comes down on it again
                    a.press();
                    g.step();
                    assertThat(a.until(() -> a.c.grounded, 2f)).isTrue();
                    assertThat(a.c.ground).as(speed + " m/s, jump " + i).isEqualTo(lift);
                    g.seconds(0.13f);
                }
                a.drop();
                g.seconds(0.25f);
                assertThat(a.c.ground).isNotEqualTo(lift);
                assertThat(a.at().y).isLessThan(g.pos(lift).y);
                g.world.destroy(a.entity);
                g.world.destroy(lift);
                g.step();
            }
        }
    }

    @Test
    void aBoardThatRisesUnderAFallingCharacterCarriesIt() {
        try (Ground g = new Ground()) {
            int lift = board(g, RigidBody.Type.KINEMATIC, 0f, 0f);
            PathMover mover = g.world.add(lift, new PathMover());
            mover.by.set(0f, 30f, 0f);
            mover.speed = 8f;
            for (int i = 0; i < 12; i++) {
                g.seconds(0.1f);
                Abler a = jumper(g, 0f, g.pos(lift).y + 1.5f + 0.03f * i);
                assertThat(a.until(() -> a.c.grounded, 1f)).as("number " + i).isTrue();
                assertThat(a.c.ground).isEqualTo(lift);
                g.world.destroy(a.entity);
            }
        }
    }

    @Test
    void otherBodiesMeetItFromBothSidesAndItIsNotForDynamicOnes() {
        try (Ground g = new Ground()) {
            int board = board(g, RigidBody.Type.STATIC, 0f, 2f);
            int crate = g.crate(40f, 0f, 0f);
            g.pos(crate).y = 4f;
            int wrong = g.crate(40f, 5f, 0f);
            g.world.get(wrong, RigidBody.class).oneWay = true;
            g.seconds(2f);
            assertThat(g.pos(crate).y).isCloseTo(2.4f, within(0.02f));
            assertThat(g.physics.hasBody(wrong)).isFalse();
            g.world.destroy(board);
            g.seconds(0.5f);
            assertThat(g.pos(crate).y).isLessThan(2f);
        }
    }
}
