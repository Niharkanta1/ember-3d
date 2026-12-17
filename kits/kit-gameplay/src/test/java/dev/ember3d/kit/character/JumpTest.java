package dev.ember3d.kit.character;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.common.Intent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** {@link Jump} on a flat plane (F3-065, criteria 1 to 3 and 10). */
class JumpTest {

    @ParameterizedTest
    @ValueSource(ints = {30, 60, 120})
    void itReachesItsHeightAtAnyStep(int steps) {
        Jumper j = new Jumper(steps);
        j.with(new Jump()).height = 2.2f;
        j.press();
        assertThat(j.top()).isCloseTo(2.2f, within(0.01f));
        assertThat(j.kinds).containsExactly(Jumped.Kind.GROUND);
        j.steps(2 * steps);
        assertThat(j.c.grounded).isTrue();
        assertThat(j.kinds).as("held is not pressed again").hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(ints = {30, 60, 120})
    void letGoAtOnceItReachesTheLeastHeight(int steps) {
        Jumper j = new Jumper(steps);
        j.with(new Jump());
        j.c.jumpAsked = true;   // pressed and let go within a frame
        assertThat(j.top()).isCloseTo(0.6f, within(0.05f));
    }

    @Test
    void letGoLaterItEndsWhereItIs() {
        Jumper j = new Jumper(60);
        j.with(new Jump());
        j.press();
        j.steps(9);
        float y = j.at().y;
        assertThat(y).isBetween(0.8f, 1.2f);
        j.c.jumpHeld = false;
        assertThat(j.top()).isCloseTo(y, within(0.02f));
    }

    @ParameterizedTest
    @ValueSource(ints = {30, 60, 120})
    void aShortWhileAfterTheEdgeItStillJumpsAndNotLater(int steps) {
        int coyote = Math.round(0.1f * steps);
        for (int late = coyote; late <= coyote + 1; late++) {
            Jumper j = new Jumper(steps);
            j.with(new Jump());
            j.at().x = 10f;   // the ground has ended
            j.steps(late);
            assertThat(j.c.grounded).isFalse();
            j.press();
            j.steps(1);
            if (late == coyote) {
                assertThat(j.kinds).containsExactly(Jumped.Kind.COYOTE);
                j.press();
                j.steps(1);
                assertThat(j.kinds).as("one jump from one edge").hasSize(1);
            } else {
                assertThat(j.kinds).isEmpty();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {30, 60, 120})
    void aPressShortlyBeforeLandingCounts(int steps) {
        Jumper probe = new Jumper(steps);
        probe.with(new Jump());
        probe.at().y = 2f;
        int lands = 0;
        do {
            probe.steps(1);
            lands++;
        } while (!probe.c.grounded);
        // The step after the one that lands can jump, so a press may come this many steps before that one.
        int buffer = (int) Math.floor(0.12f * steps + 1e-3f);
        for (int early = buffer; early <= buffer + 1; early++) {
            Jumper j = new Jumper(steps);
            j.with(new Jump());
            j.at().y = 2f;
            j.steps(lands - early);
            j.press();
            j.steps(early);
            assertThat(j.c.grounded).isTrue();
            j.steps(1);
            assertThat(j.kinds).as(early + " steps before").hasSize(early == buffer ? 1 : 0);
        }
    }

    @Test
    void jumpsInTheAirAreCountedAndGivenBackByTheGround() {
        Jumper j = new Jumper(60);
        j.with(new Jump()).airJumps = 2;
        for (int round = 0; round < 2; round++) {
            j.kinds.clear();
            for (int i = 0; i < 4; i++) {
                j.press();
                j.steps(10);
            }
            assertThat(j.kinds).containsExactly(Jumped.Kind.GROUND, Jumped.Kind.AIR, Jumped.Kind.AIR);
            j.steps(120);
            assertThat(j.c.grounded).isTrue();
        }
    }

    @Test
    void aJumpInTheAirReachesItsOwnHeight() {
        Jumper j = new Jumper(60);
        j.with(new Jump()).airJumps = 1;
        j.press();
        j.steps(25);
        float from = j.at().y;
        j.press();
        assertThat(j.top() - from).isCloseTo(1.3f, within(0.01f));
    }

    @Test
    void itFallsQuickerThanItRises() {
        Jumper j = new Jumper(60);
        j.with(new Jump());
        j.press();
        j.top();
        float v = j.c.velocity.y;
        j.steps(1);
        assertThat(v - j.c.velocity.y).isCloseTo(25f * 1.5f / 60f, within(0.001f));
    }

    @Test
    void launchJumpsWhereverItIsAndWithoutTheButton() {
        Jumper j = new Jumper(60);
        Jump jump = j.with(new Jump());
        jump.launch(3f);
        assertThat(j.top()).isCloseTo(3f, within(0.01f));
        float from = j.at().y;
        jump.launch(1f);
        assertThat(j.top() - from).isCloseTo(1f, within(0.01f));
        assertThat(j.kinds).containsExactly(Jumped.Kind.LAUNCH, Jumped.Kind.LAUNCH);
        assertThatThrownBy(() -> jump.launch(-1f)).hasMessageContaining("above 0");
    }

    @Test
    void itTakesARisingPlatformsSpeedAndTheLeastHeightIsStillRight() {
        Jumper j = new Jumper(60);
        j.with(new Jump());
        j.flat.rises = 3f;
        j.steps(1);
        j.c.jumpAsked = true;   // let go at once
        float top = 0f;   // above a platform that goes on rising
        for (int i = 1; i < 40; i++) {
            j.steps(1);
            if (j.c.grounded) {
                break;
            }
            top = Math.max(top, j.at().y - 3f * i / 60f);
        }
        assertThat(top).isCloseTo(0.6f, within(0.05f));
    }

    @Test
    void anIntentJumpsAndTheRequestIsUsedUp() {
        Jumper j = new Jumper(60);
        j.with(new Jump());
        Intent intent = j.with(new Intent());
        intent.jump = true;
        intent.jumpHeld = true;
        assertThat(j.top()).isCloseTo(1.6f, within(0.01f));
        assertThat(intent.jump).isFalse();
    }

    @Test
    void withoutJumpNothingHappens() {
        Jumper j = new Jumper(60);
        j.press();
        j.steps(5);
        assertThat(j.at().y).isZero();
        assertThat(j.kinds).isEmpty();
    }

    @Test
    void aCharacterThatIsMovedByOthersDoesNotJump() {
        Jumper j = new Jumper(60);
        j.with(new Jump());
        j.press();
        j.c.takeMotion(0f, 0f, 0.1f, 0f);
        j.steps(1);
        assertThat(j.kinds).isEmpty();
        assertThat(j.world.get(j.hero, Transform.class).position.y).isZero();
    }
}
