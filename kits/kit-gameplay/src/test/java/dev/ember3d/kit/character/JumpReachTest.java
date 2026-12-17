package dev.ember3d.kit.character;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

/** {@link JumpReach} agrees with what the character does (F3-065, criterion 9). */
class JumpReachTest {

    /** Where the feet pass a height on the way down, between two steps. */
    private static float jumped(float speed, float height, float difference) {
        Jumper j = new Jumper(120);
        j.c.speed = speed;
        j.with(new Jump()).height = height;
        j.at().set(-200f, 0f, 0f);
        j.c.moveX = 1f;
        j.steps(60);
        j.at().set(10f, 0f, 0f);   // the plane ends here, so it can fall below its height
        j.c.grounded = true;
        j.press();
        float x = j.at().x;
        float lastX = x;
        float lastY = 0f;
        for (int i = 0; i < 2000; i++) {
            j.steps(1);
            float y = j.at().y;
            if (y <= difference && y < lastY) {
                return lastX + (j.at().x - lastX) * (lastY - difference) / (lastY - y) - x;
            }
            lastX = j.at().x;
            lastY = y;
        }
        throw new AssertionError("it never came down to " + difference);
    }

    @Test
    void itAgreesWithTheCharacter() {
        for (float speed : new float[] {3f, 6f}) {
            for (float height : new float[] {1.6f, 2.2f}) {
                CharacterController c = new CharacterController();
                c.speed = speed;
                Jump jump = new Jump();
                jump.height = height;
                JumpReach reach = JumpReach.of(c, jump);
                for (float d = -3f; d <= 1.5f; d += 0.5f) {
                    assertThat(reach.distance(d)).as(speed + " m/s, " + height + " m, down to " + d)
                            .isCloseTo(jumped(speed, height, d), within(0.05f));
                }
            }
        }
    }

    @Test
    void whatIsTooHighIsOutOfReach() {
        JumpReach reach = JumpReach.of(new CharacterController(), new Jump());
        assertThat(reach.height()).isEqualTo(1.6f);
        assertThat(reach.distance(1.61f)).isEqualTo(-1f);
        assertThat(reach.distance(1.6f)).isGreaterThan(1.5f);
    }

    @Test
    void aLongFallHasItsFastestSpeed() {
        CharacterController c = new CharacterController();
        c.maxFall = 10f;
        JumpReach reach = JumpReach.of(c, new Jump());
        assertThat(reach.time(-30f) - reach.time(-20f)).isCloseTo(1f, within(0.001f));
    }
}
