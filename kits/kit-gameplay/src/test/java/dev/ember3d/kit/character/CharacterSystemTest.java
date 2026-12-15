package dev.ember3d.kit.character;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import org.junit.jupiter.api.Test;

/** The character motor (F3-028), criteria 1-5, in a 10 x 10 m room at a 60 Hz fixed step. */
class CharacterSystemTest extends CharacterTestBase {

    static final float EPS = 1e-3f;

    @Test
    void walkingAcceleratesToSpeedAndShortensLongMoves() {   // criterion 1
        int e = character(0f, 0f);
        CharacterMotor m = motor(e);
        m.moveX = 1f;
        frames(1);
        assertThat(m.velocityX).isCloseTo(1f, within(EPS));   // 60 m/s² for one step
        frames(5);
        assertThat(m.velocityX).isCloseTo(6f, within(EPS));
        frames(10);
        assertThat(m.velocityX).isCloseTo(6f, within(EPS));
        m.moveX = 0f;
        m.moveZ = 3f;   // shortened to 1
        m.acceleration = 0f;
        frames(1);
        assertThat(m.velocityX).isZero();
        assertThat(m.velocityZ).isCloseTo(6f, within(EPS));
        m.moveZ = 0.5f;
        frames(1);
        assertThat(m.velocityZ).isCloseTo(3f, within(EPS));
    }

    @Test
    void wallsSlideMoversAndOthersMoveDirectly() {   // criterion 2
        int e = character(4f, 0f);
        CharacterMotor m = motor(e);
        m.acceleration = 0f;
        m.moveX = 0.8f;
        m.moveZ = 0.6f;
        frames(60);
        Vector3 p = transform(e).position;
        assertThat(p.x).isCloseTo(4.6f, within(0.01f));   // against the wall at x 5, radius 0.4
        assertThat(p.z).isGreaterThan(2f);   // slid along it

        int ghost = world.create();
        world.add(ghost, new Transform()).teleport(4f, 0f, 0f);
        CharacterMotor g = world.add(ghost, new CharacterMotor());
        g.acceleration = 0f;
        g.moveX = 1f;
        frames(30);
        assertThat(transform(ghost).position.x).isCloseTo(7f, within(EPS));   // no Mover: straight through
    }

    @Test
    void turningTakesTheShorterWayAtTurnSpeed() {   // criterion 3
        int e = character(0f, 0f);
        CharacterMotor m = motor(e);
        m.faceX = -1f;
        frames(1);
        assertThat(m.yaw).isCloseTo(-12f, within(EPS));   // 720 °/s
        frames(7);
        assertThat(m.yaw).isCloseTo(-90f, within(EPS));
        Vector3 forward = transform(e).getForward(new Vector3());
        assertThat(forward.x).isCloseTo(-1f, within(EPS));
        assertThat(forward.z).isCloseTo(0f, within(EPS));

        int f = character(-2f, 2f);
        transform(f).setRotation(170f, 0f, 0f);   // the motor starts from the Transform's yaw
        CharacterMotor n = motor(f);
        n.faceX = (float) Math.sin(Math.toRadians(-170));
        n.faceZ = (float) Math.cos(Math.toRadians(-170));
        frames(1);
        assertThat(n.yaw).isCloseTo(-178f, within(0.01f));   // through 180, not back through 0

        m.faceX = 0f;   // no facing: the direction of motion
        m.moveZ = 1f;
        frames(30);
        assertThat(m.yaw).isCloseTo(0f, within(EPS));
    }

    @Test
    void aDodgeTravelsItsDistanceOnceInItsCooldownAndProtects() {   // criterion 4
        int e = character(0f, -4f);
        CharacterMotor m = motor(e);
        m.acceleration = 0f;
        m.moveZ = 1f;
        frames(1);
        float start = transform(e).position.z;
        m.dodge();
        frames(5);
        assertThat(m.dodging).isTrue();
        assertThat(health.isInvulnerable(e)).isTrue();
        assertThat(health.damage(e, 1, World.NONE, 0f, 0f, 0f)).isFalse();
        frames(10);   // 15 steps = 0.25 s
        assertThat(m.dodging).isFalse();
        assertThat(transform(e).position.z - start).isCloseTo(4f, within(EPS));
        assertThat(count(DodgeStarted.class)).isEqualTo(1);
        DodgeStarted d = (DodgeStarted) seen.get(0);
        assertThat(d.entity()).isEqualTo(e);
        assertThat(d.dirZ()).isCloseTo(1f, within(EPS));
        assertThat(health.isInvulnerable(e)).isFalse();
        assertThat(health.damage(e, 1, World.NONE, 0f, 0f, 0f)).isTrue();

        m.dodge();   // 0.35 s of the 0.6 s cooldown are left
        frames(1);
        assertThat(m.dodging).isFalse();
        assertThat(m.dodges).isEqualTo(1);
        frames(25);
        m.moveZ = 0f;
        m.dodge();   // standing still: along the facing (+Z, where it walked)
        frames(1);
        assertThat(m.dodges).isEqualTo(2);
        assertThat(((DodgeStarted) seen.get(1)).dirZ()).isCloseTo(1f, within(EPS));
    }

    @Test
    void knockbackPushesAddUpAndComeFromDamage() {   // criterion 5
        int e = character(0f, 0f);
        CharacterMotor m = motor(e);
        m.knockback(1f, 0f);
        m.knockback(0f, -0.5f);
        frames(9);   // 0.15 s
        assertThat(transform(e).position.x).isCloseTo(1f, within(EPS));
        assertThat(transform(e).position.z).isCloseTo(-0.5f, within(EPS));
        frames(5);
        assertThat(transform(e).position.x).isCloseTo(1f, within(EPS));

        health.damage(e, 1, World.NONE, -1.5f, 0f, 0f);
        frames(20);
        assertThat(transform(e).position.x).isCloseTo(-0.5f, within(EPS));

        m.takesKnockback = false;
        frames(60);   // past the invulnerability
        assertThat(health.damage(e, 1, World.NONE, 2f, 0f, 0f)).isTrue();
        frames(20);
        assertThat(transform(e).position.x).isCloseTo(-0.5f, within(EPS));

        for (int i = 0; i < 6; i++) {   // more pushes than kept apart: merged, nothing lost
            m.knockback(0.25f, 0f);
        }
        frames(20);
        assertThat(transform(e).position.x).isCloseTo(1f, within(EPS));
    }

    /** F3-053: heavy characters take a share of the knockback. */
    @Test
    void theKnockbackScaleScalesDamageOnly() {
        int e = character(0f, 0f);
        motor(e).knockbackScale = 0.3f;
        health.damage(e, 1, World.NONE, 2f, 0f, 0f);
        frames(20);
        assertThat(transform(e).position.x).isCloseTo(0.6f, within(EPS));
        motor(e).knockback(1f, 0f);
        frames(20);
        assertThat(transform(e).position.x).isCloseTo(1.6f, within(EPS));
    }
}
