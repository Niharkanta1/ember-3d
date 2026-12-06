package dev.ember3d.kit.character;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.kit.common.Intent;
import org.junit.jupiter.api.Test;

/** An Intent steers the motor (F3-030, criterion 1); the weapon and the control have theirs in their own tests. */
class IntentTest extends CharacterTestBase {

    @Test
    void theIntentsMoveFaceAndDodgeDriveTheMotor() {
        int e = character(0f, 0f);
        CharacterMotor m = motor(e);
        m.acceleration = 0f;
        m.turnSpeed = 0f;
        Intent in = world.add(e, new Intent());
        in.moveX = 1f;
        in.faceZ = -1f;
        frames(1);
        assertThat(m.moveX).isEqualTo(1f);
        assertThat(transform(e).position.x).isCloseTo(m.speed / 60f, within(1e-3f));
        assertThat(Math.abs(m.yaw)).isCloseTo(180f, within(0.5f));   // facing -Z while moving +X
        m.moveX = 0f;   // the intent wins every step
        frames(1);
        assertThat(m.moveX).isEqualTo(1f);

        in.dodge = true;
        frames(1);
        assertThat(m.dodges).isEqualTo(1);
        assertThat(in.dodge).isFalse();   // used once
        frames(60);
        assertThat(m.dodges).isEqualTo(1);
    }
}
