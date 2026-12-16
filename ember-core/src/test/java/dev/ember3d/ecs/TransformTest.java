package dev.ember3d.ecs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.Test;

/** F3-001: the local side of {@link Transform}: conventions, rotation helpers, directions, interpolation. */
class TransformTest {

    private static final float EPS = 1e-4f;

    private final Transform t = new Transform();
    private final Vector3 out = new Vector3();

    static void assertVector(Vector3 v, float x, float y, float z) {
        assertThat(v.x).as("x of %s", v).isCloseTo(x, within(EPS));
        assertThat(v.y).as("y of %s", v).isCloseTo(y, within(EPS));
        assertThat(v.z).as("z of %s", v).isCloseTo(z, within(EPS));
    }

    @Test
    void defaultsAreTheIdentity() {
        assertVector(t.position, 0, 0, 0);
        assertThat(t.rotation).isEqualTo(new Quaternion());
        assertVector(t.scale, 1, 1, 1);
        assertThat(t.getParent()).isEqualTo(World.NONE);
    }

    @Test
    void identityFacesPlusZWithUpPlusYAndRightMinusX() {
        assertVector(t.getForward(out), 0, 0, 1);
        assertVector(t.getUp(out), 0, 1, 0);
        assertVector(t.getRight(out), -1, 0, 0);
    }

    @Test
    void yawNinetyTurnsForwardFromPlusZToPlusX() {
        t.setRotation(90f, 0f, 0f);

        assertVector(t.getForward(out), 1, 0, 0);
        assertVector(t.getRight(out), 0, 0, 1);
        assertVector(t.getUp(out), 0, 1, 0);
    }

    @Test
    void pitchAndRollFollowLibGdxEulerAngles() {
        t.setRotation(0f, -90f, 0f);
        assertVector(t.getForward(out), 0, 1, 0);

        t.setRotation(0f, 0f, 90f);
        assertVector(t.getForward(out), 0, 0, 1);
        assertVector(t.getUp(out), -1, 0, 0);
    }

    @Test
    void rotateUsesTheLocalAxis() {
        t.setRotation(90f, 0f, 0f);                       // facing +X
        t.rotate(new Vector3(1, 0, 0), -90f);             // pitch up around the local X axis

        assertVector(t.getForward(out), 0, 1, 0);
        assertThat(t.rotation.len()).isCloseTo(1f, within(EPS));
    }

    @Test
    void rotateWithAZeroAxisDoesNothing() {
        t.setRotation(30f, 0f, 0f);
        Quaternion before = new Quaternion(t.rotation);

        t.rotate(new Vector3(), 45f);

        assertThat(t.rotation).isEqualTo(before);
    }

    @Test
    void lookAtTurnsForwardTowardsThePointKeepingUp() {
        t.position.set(1, 0, 1);
        t.lookAt(4, 0, 5);

        assertVector(t.getForward(out), 0.6f, 0, 0.8f);
        assertVector(t.getUp(out), 0, 1, 0);
    }

    @Test
    void lookAtStraightUpAndAtItsOwnPosition() {
        t.lookAt(0, 5, 0);
        assertVector(t.getForward(out), 0, 1, 0);

        t.lookAt(0, -5, 0);
        assertVector(t.getForward(out), 0, -1, 0);

        Quaternion before = new Quaternion(t.rotation);
        t.lookAt(0, 0, 0);
        assertThat(t.rotation).isEqualTo(before);
    }

    @Test
    void teleportAndSkipInterpolationStopBlending() {
        t.position.set(10, 0, 0);
        t.teleport(new Vector3(3, 4, 5));
        assertVector(t.getInterpolatedPosition(0.5f, out), 3, 4, 5);

        t.storePrevious();
        t.position.set(9, 9, 9);
        t.setRotation(90f, 0f, 0f);
        t.scale.set(2, 2, 2);
        t.skipInterpolation();

        assertVector(t.getInterpolatedPosition(0.25f, out), 9, 9, 9);
        assertVector(t.getInterpolatedScale(0.25f, out), 2, 2, 2);
        assertThat(t.getInterpolatedRotation(0.25f, new Quaternion()).getYaw()).isCloseTo(90f, within(1e-3f));
    }

    @Test
    void interpolationEndpointsAreThePreviousAndCurrentState() {
        t.storePrevious();
        t.position.set(4, 0, 0);
        t.setRotation(60f, 0f, 0f);

        assertVector(t.getInterpolatedPosition(0f, out), 0, 0, 0);
        assertVector(t.getInterpolatedPosition(1f, out), 4, 0, 0);
        assertThat(t.getInterpolatedRotation(0f, new Quaternion()).getYaw()).isCloseTo(0f, within(1e-3f));
        assertThat(t.getInterpolatedRotation(1f, new Quaternion()).getYaw()).isCloseTo(60f, within(1e-3f));
    }

    @Test
    void jumpsCountsTeleportsAndNotMovements() {
        Transform t = new Transform();
        int before = t.jumps();
        t.position.set(1f, 2f, 3f);
        assertThat(t.jumps()).isEqualTo(before);
        t.teleport(4f, 5f, 6f);
        t.skipInterpolation();
        assertThat(t.jumps()).isEqualTo(before + 2);
    }
}
