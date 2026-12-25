package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.BoneAttachment;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.character.AimBody;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The body follows the aim, and both hands keep to the weapon (F3-161, criterion 3). */
class AimBodyTest {

    private final Dolls d = new Dolls(0f, 0f, 0f);
    private final AimBody body = d.g.world.add(d.hero, new AimBody());
    private final int rifle = d.g.world.create();
    private float worst;

    AimBodyTest() {
        d.g.world.add(rifle, new Transform());
        d.g.world.transforms().setParent(rifle, d.hero, false);
        d.g.world.add(rifle, new BoneAttachment("handslot.r")).turn.set(90f, 0f, 0f);
        body.weapon = d.g.world.ref(rifle);
        body.second.set(0f, 0.02f, 0.14f);
        body.eye.set(0f, 0.85f, 0f);   // the dummy has a large head and short arms
        body.hold.set(0.1f, 0f, 0.16f);
        body.carries = true;
        body.carry.set(0.05f, 0.02f, 0.22f);
        d.animator.clip = "2H_Ranged_Aiming";
        for (int i = 0; i < 30; i++) {
            d.frame(Ground.STEP);
        }
    }

    @AfterEach
    void close() {
        d.close();
    }

    /** The weapon as it was drawn. */
    private Matrix4 weapon() {
        return d.g.world.transforms().getInterpolatedWorldMatrix(rifle, d.time.alpha(), new Matrix4());
    }

    private void frame(double seconds) {
        d.frame(seconds);
        worst = Math.max(worst, new Vector3(body.second).mul(weapon()).dst(d.at("hand.l")));
    }

    @Test
    void bothHandsStayOnItThroughAimingRecoilAndTurning() {
        for (int i = 0; i < 400; i++) {
            d.rig.aim = Math.min(1f, i / 20f);
            d.rig.yaw += i % 100 < 50 ? 4f : -3f;
            d.rig.pitch = 45f * (float) Math.sin(i * 0.07f);
            if (i % 7 == 0) {
                body.kick();
            }
            if (i == 200) {
                d.input.source().keyDown(Keys.D);
                d.animator.clip = "Running_Strafe_Right";
            }
            frame(0.013);
            if (i > 30) {
                Vector3 front = new Vector3(0f, 0f, 1f).rot(weapon()).nor();
                assertThat(front.dot(d.rig.ahead)).as("the barrel in frame " + i).isGreaterThan(0.99f);
            }
        }
        System.out.printf("the second hand is at most %.1f mm off%n", worst * 1000f);
        assertThat(worst).isLessThan(0.01f);
    }

    @Test
    void theFeetStepRoundOnlyWhenTheAimIsFarToTheSide() {
        d.rig.aim = 1f;
        frame(0.02);
        d.rig.yaw = 60f;
        for (int i = 0; i < 30; i++) {
            frame(0.016);
        }
        assertThat(d.g.walker(d.hero).yaw).as("the back alone turns").isBetween(-1f, 1f);
        assertThat(body.turned).isBetween(59f, 61f);
        d.rig.yaw = 75f;
        boolean stepped = false;
        for (int i = 0; i < 40; i++) {
            frame(0.016);
            stepped |= body.stepping;
        }
        assertThat(stepped).isTrue();
        assertThat(body.stepping).isFalse();
        assertThat(d.g.walker(d.hero).yaw).isBetween(70f, 76f);
    }

    @Test
    void itGoesBackwardsSlowerAndLooksAhead() {
        d.rig.aim = 1f;
        d.input.source().keyDown(Keys.S);
        for (int i = 0; i < 40; i++) {
            frame(0.016);
        }
        Vector3 v = d.g.walker(d.hero).velocity;
        assertThat(v.z).isBetween(-5f * body.backwardsShare - 0.05f, -5f * body.backwardsShare + 0.05f);
        assertThat(Math.abs(d.g.walker(d.hero).yaw)).isLessThan(1f);
        d.rig.aim = 0f;
        for (int i = 0; i < 60; i++) {
            frame(0.016);
        }
        assertThat(d.g.walker(d.hero).velocity.z).as("free, it turns and runs").isLessThan(-4.9f);
    }

    @Test
    void theHeadIsWhereItWasWhenNothingIsAimedAt() {
        body.grip = 0f;
        d.rig.pitch = 50f;
        frame(0.0);
        Quaternion q = d.bone("chest").getRotation(new Quaternion(), true);
        d.g.world.remove(d.hero, AimBody.class);
        frame(0.0);
        assertThat(Math.abs(q.dot(d.bone("chest").getRotation(new Quaternion(), true)))).isGreaterThan(0.9999f);
    }
}
