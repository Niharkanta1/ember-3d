package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.kit.character.Crouch;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.RigidBody;
import org.junit.jupiter.api.Test;

/** Crouching under things (F3-127, criterion 4). */
class CrouchTest {

    /** Under a slab of 2 m along Z whose lower side is at 1.2 m. */
    private static Abler before(Ground g) {
        g.floor();
        g.box(RigidBody.Type.STATIC, 3f, 0.2f, 1f, 0f, 1.4f, 3f);
        return new Abler(g, 0f, 0f, 0f);
    }

    @Test
    void standingItDoesNotFitUnderTheSlab() {
        try (Ground g = new Ground()) {
            Abler a = before(g);
            a.with(new Crouch());
            a.go(0f, 1f);
            g.seconds(2f);
            assertThat(a.at().z).isLessThan(2f);
        }
    }

    @Test
    void crouchedItFitsAndStandsUpOnlyWhereThereIsRoom() {
        try (Ground g = new Ground()) {
            Abler a = before(g);
            Crouch crouch = a.with(new Crouch());
            g.step();
            float stands = g.world.get(a.entity, CapsuleBody.class).height;
            a.intent.crouch = true;
            g.seconds(0.3f);
            assertThat(crouch.crouched).isTrue();
            assertThat(crouch.lowered).isCloseTo(stands - 1.1f, within(1e-3f));
            assertThat(a.at().y).as("its feet stay").isCloseTo(0f, within(0.03f));
            a.go(0f, 1f);
            assertThat(a.until(() -> a.at().z > 3f, 3f)).isTrue();
            a.go(0f, 0f);
            a.intent.crouch = false;
            g.seconds(0.5f);
            assertThat(crouch.crouched).as("no room").isTrue();
            assertThat(a.c.grounded).isTrue();
            a.go(0f, 1f);
            assertThat(a.until(() -> !crouch.crouched, 3f)).isTrue();
            assertThat(a.at().z).isGreaterThan(4f);
            g.seconds(0.3f);
            assertThat(crouch.lowered).isZero();
            assertThat(g.world.get(a.entity, CapsuleBody.class).height).isCloseTo(stands, within(1e-3f));
        }
    }

    @Test
    void itIsSlowerCrouched() {
        try (Ground g = new Ground()) {
            g.floor();
            Abler a = new Abler(g, 0f, 0f, 0f);
            a.with(new Crouch());
            a.intent.crouch = true;
            a.go(0f, 1f);
            g.seconds(1f);
            float from = a.at().z;
            g.seconds(1f);
            assertThat(a.at().z - from).isCloseTo(a.c.speed * 0.5f, within(0.1f));
        }
    }

    @Test
    void goingDownAndUpOnTheSpotNeverLeavesTheGround() {
        try (Ground g = new Ground()) {
            g.floor();
            Abler a = new Abler(g, 0f, 0f, 0f);
            a.with(new Crouch());
            g.seconds(0.2f);
            for (int i = 0; i < 120; i++) {
                a.intent.crouch = i / 10 % 2 == 0;
                g.step();
                assertThat(a.c.grounded).as("step " + i).isTrue();
                assertThat(a.at().y).isBetween(-0.03f, 0.05f);
            }
        }
    }
}
