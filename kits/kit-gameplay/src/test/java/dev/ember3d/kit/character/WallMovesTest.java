package dev.ember3d.kit.character;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

/** {@link WallMoves} between flat walls (F3-065, criteria 3, 4 and 10). */
class WallMovesTest {

    private final Jumper j = new Jumper(60);

    /** At the wall at z = 5, high up and falling. */
    private WallMoves atTheWall() {
        WallMoves walls = j.with(new WallMoves());
        j.at().set(0f, 50f, 4.95f);
        j.c.moveZ = 1f;
        j.steps(20);
        return walls;
    }

    @Test
    void itSlidesWhileItPushes() {
        WallMoves walls = atTheWall();
        assertThat(walls.sliding).isTrue();
        float y = j.at().y;
        j.steps(60);
        assertThat(y - j.at().y).isCloseTo(2.5f, within(0.01f));
        j.c.moveZ = 0f;
        j.steps(10);
        assertThat(walls.sliding).isFalse();
        assertThat(j.c.velocity.y).isLessThan(-5f);
    }

    @Test
    void itSlidesEvenlyWithoutShaking() {
        WallMoves walls = atTheWall();
        for (int i = 0; i < 120; i++) {
            j.steps(1);
            assertThat(walls.sliding).as("step " + i).isTrue();
        }
    }

    @Test
    void aWallOfAnotherLayerOrOneThatLeansIsNone() {
        j.flat.layer = 3;
        WallMoves walls = j.with(new WallMoves());
        walls.mask = ~(1 << 3);
        j.at().set(0f, 50f, 4.95f);
        j.c.moveZ = 1f;
        j.steps(30);
        assertThat(walls.sliding).isFalse();
        walls.mask = ~0;
        j.steps(1);
        assertThat(walls.sliding).isTrue();
    }

    @Test
    void itJumpsUpAndAwayAlsoWithoutJump() {
        atTheWall();
        float y = j.at().y;
        j.press();
        j.steps(1);
        assertThat(j.c.velocity.z).isCloseTo(-5f, within(0.01f));
        assertThat(j.top() - y).isCloseTo(1.6f, within(0.02f));
        assertThat(j.kinds).containsExactly(Jumped.Kind.WALL);
    }

    @Test
    void steeringBackIsIgnoredForAMoment() {
        atTheWall();
        j.press();
        j.steps(9);   // 0.15 s
        assertThat(j.c.wantZ).isEqualTo(-1f);
        j.steps(2);
        assertThat(j.c.wantZ).isEqualTo(1f);
    }

    @Test
    void aJumpRightAfterLeavingTheWallStillCounts() {
        atTheWall();
        j.c.moveZ = -1f;
        j.steps(5);
        j.press();
        j.steps(1);
        assertThat(j.kinds).containsExactly(Jumped.Kind.WALL);
        j.steps(12);
        j.press();
        j.steps(1);
        assertThat(j.kinds).as("too late").hasSize(1);
    }

    @Test
    void aShaftCanBeClimbed() {
        j.with(new WallMoves());
        j.with(new Jump());
        j.flat.lowWall = 5f - 1.8f;   // 2.5 m between the walls, less the character's width
        j.at().set(0f, 0f, 4f);
        j.c.moveZ = 1f;
        j.press();
        for (int i = 0; i < 600; i++) {
            j.steps(1);
            if (j.c.wall != dev.ember3d.ecs.World.NONE && !j.c.grounded && j.c.velocity.y < 2f) {
                j.c.moveZ = j.c.wallNormal.z;
                j.press();
            }
        }
        assertThat(j.at().y).isGreaterThan(15f);
    }

    @Test
    void oneWallAloneCannot() {
        for (int airJumps = 0; airJumps < 2; airJumps++) {
            Jumper one = new Jumper(60);
            one.with(new WallMoves());
            one.with(new Jump()).airJumps = airJumps;
            one.at().set(0f, 0f, 4.8f);
            one.c.moveZ = 1f;
            one.press();
            float top = 0f;
            for (int i = 0; i < 1200; i++) {
                one.steps(1);
                top = Math.max(top, one.at().y);
                if (!one.c.grounded && one.c.velocity.y < 0f) {
                    one.press();   // as often as it can
                }
            }
            assertThat(top).as(airJumps + " jumps in the air").isLessThan(airJumps == 0 ? 3.5f : 6.5f);
        }
    }

    @Test
    void anotherWallGivesTheJumpsInTheAirBack() {
        WallMoves walls = j.with(new WallMoves());
        Jump jump = j.with(new Jump());
        jump.airJumps = 1;
        j.flat.lowWall = 3.2f;
        j.at().set(0f, 60f, 4.95f);
        j.c.moveZ = 1f;
        j.steps(10);
        j.press();
        j.steps(1);
        assertThat(jump.airLeft).isEqualTo(1);
        j.c.moveZ = -1f;
        j.steps(5);
        j.press();
        j.steps(1);
        assertThat(jump.airLeft).isZero();
        while (!walls.sliding) {
            j.steps(1);
        }
        j.press();
        j.steps(1);
        assertThat(j.kinds).containsExactly(Jumped.Kind.WALL, Jumped.Kind.AIR, Jumped.Kind.WALL);
        assertThat(jump.airLeft).isEqualTo(1);
    }
}
