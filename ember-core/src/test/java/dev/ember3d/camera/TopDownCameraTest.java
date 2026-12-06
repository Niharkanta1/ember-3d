package dev.ember3d.camera;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.Test;

/** The top-down rig (F3-019, acceptance criteria 1-6). */
class TopDownCameraTest {

    static final double FRAME = 1.0 / 60.0;

    final CameraHarness h = new CameraHarness();

    TopDownCamera rig(int target) {
        int camera = h.world.create();
        TopDownCamera rig = h.world.add(camera, new TopDownCamera());
        rig.target = h.ref(target);
        rig.smoothing = 0f;
        h.world.addSystem(new TopDownCameraSystem(h.world, h.camera, h.time));
        return rig;
    }

    @Test
    void placesTheEyeAtDistancePitchAndYawOverTheTarget() {
        TopDownCamera rig = rig(h.target(3f, 0f, 4f));
        rig.distance = 10f;
        rig.pitch = 60f;
        rig.focusOffset.set(0f, 1f, 0f);
        h.frame(FRAME);

        float horizontal = 10f * MathUtils.cosDeg(60f);
        assertThat(h.camera.position.x).isCloseTo(3f, within(1e-4f));
        assertThat(h.camera.position.y).isCloseTo(1f + 10f * MathUtils.sinDeg(60f), within(1e-4f));
        assertThat(h.camera.position.z).isCloseTo(4f - horizontal, within(1e-4f));   // yaw 0 looks along +Z
        assertThat(h.lookedAt(10f).epsilonEquals(new Vector3(3f, 1f, 4f), 1e-4f)).isTrue();
        assertThat(h.camera.fieldOfView).isEqualTo(50f);

        rig.yaw = 90f;   // now looks along +X
        h.frame(FRAME);
        assertThat(h.camera.direction.x).isGreaterThan(0.4f);
        assertThat(h.camera.direction.z).isCloseTo(0f, within(1e-4f));
    }

    @Test
    void deadZoneHoldsTheFocusUntilTheTargetLeavesIt() {
        int target = h.target(0f, 0f, 0f);
        TopDownCamera rig = rig(target);
        rig.deadZone.set(2f, 4f);
        h.frame(FRAME);

        h.move(target, 0.9f, 0f, -1.9f);
        h.frame(FRAME);
        assertThat(rig.focus.x).isZero();
        assertThat(rig.focus.z).isZero();

        h.move(target, 1.5f, 0f, -2.5f);
        h.frame(FRAME);
        assertThat(rig.focus.x).isCloseTo(0.5f, within(1e-5f));    // the overshoot past the 1 m half-width
        assertThat(rig.focus.z).isCloseTo(-0.5f, within(1e-5f));   // past the 2 m half-depth
    }

    @Test
    void smoothingDoesNotDependOnTheFrameRate() {
        float at60 = followAfterOneSecond(60);
        float at30 = followAfterOneSecond(30);

        assertThat(at60).isBetween(0.1f, 9.9f);
        assertThat(at30).isCloseTo(at60, within(0.01f));
    }

    private float followAfterOneSecond(int fps) {
        CameraHarness harness = new CameraHarness();
        int target = harness.target(0f, 0f, 0f);
        int camera = harness.world.create();
        TopDownCamera rig = harness.world.add(camera, new TopDownCamera());
        rig.target = harness.ref(target);
        rig.smoothing = 2f;
        harness.world.addSystem(new TopDownCameraSystem(harness.world, harness.camera, harness.time));
        harness.frame(1.0 / fps);
        harness.move(target, 10f, 0f, 0f);
        harness.frames(fps, 1.0 / fps);
        return rig.focus.x;
    }

    @Test
    void looksAheadAlongMovementAndAimAndComesBackWhenStopped() {
        int target = h.target(0f, 0f, 0f);
        TopDownCamera rig = rig(target);
        rig.lookAhead = 2f;
        rig.lookAheadSpeed = 6f;
        rig.lookAheadSmoothing = 0f;
        h.frame(FRAME);

        float x = 0f;
        for (int i = 0; i < 10; i++) {   // 6 m/s along +X
            x += 0.1f;
            h.move(target, x, 0f, 0f);
            h.frame(FRAME);
        }
        assertThat(rig.focus.x - x).isCloseTo(2f, within(0.05f));

        rig.aim.set(0f, 0f, -1f);
        h.move(target, x, 0f, 0f);
        h.frame(FRAME);
        assertThat(rig.focus.z).isCloseTo(-2f, within(1e-4f));
        assertThat(rig.focus.x).isCloseTo(x, within(1e-4f));

        rig.aim.setZero();
        h.frame(FRAME);   // the target stands still
        assertThat(rig.focus.x).isCloseTo(x, within(1e-4f));
        assertThat(rig.focus.z).isCloseTo(0f, within(1e-4f));
    }

    @Test
    void boundsClampTheFocus() {
        TopDownCamera rig = rig(h.target(50f, 0f, -50f));
        rig.bounds = new Rectangle(-10f, -5f, 20f, 10f);
        h.frame(FRAME);

        assertThat(rig.focus.x).isEqualTo(10f);
        assertThat(rig.focus.z).isEqualTo(-5f);
    }

    @Test
    void pixelSnapPutsTheEyeOnWholeSnappedPixels() {
        int target = h.target(0f, 0f, 0f);
        TopDownCamera rig = rig(target);
        rig.pixelSnap = 4f;
        rig.distance = 12f;
        rig.fieldOfView = 50f;
        float step = 2f * 12f * (float) Math.tan(Math.toRadians(25.0)) * 4f / 720f;
        Vector3 right = new Vector3();
        Vector3 up = new Vector3();
        for (float x : new float[] {0.013f, 0.27f, 1.111f, -3.33f}) {
            h.move(target, x, 0.2f, x * 0.7f);
            h.frame(FRAME);
            right.set(h.camera.direction).crs(Vector3.Y).nor();
            up.set(right).crs(h.camera.direction).nor();
            assertThat(wholeSteps(h.camera.position.dot(right), step)).isTrue();
            assertThat(wholeSteps(h.camera.position.dot(up), step)).isTrue();
            assertThat(rig.focus.x).isEqualTo(x);   // the focus itself is not snapped
        }
    }

    private static boolean wholeSteps(float value, float step) {
        float steps = value / step;
        return Math.abs(steps - Math.round(steps)) < 1e-2f;
    }

    @Test
    void withoutATargetTheGameMovesTheFocus() {
        int camera = h.world.create();
        TopDownCamera rig = h.world.add(camera, new TopDownCamera());
        h.world.addSystem(new TopDownCameraSystem(h.world, h.camera, h.time));
        rig.focus.set(5f, 0f, 5f);
        h.frame(FRAME);

        assertThat(h.lookedAt(rig.distance).epsilonEquals(new Vector3(5f, 0f, 5f), 1e-4f)).isTrue();
    }

    @Test
    void badSettingsAreClamped() {
        TopDownCamera rig = rig(h.target(0f, 0f, 0f));
        rig.pitch = 120f;
        rig.distance = -3f;
        h.frame(FRAME);

        assertThat(h.camera.position.y).isLessThan(0.1f);   // 0.01 m above, at pitch 89
        assertThat(h.camera.position.y).isGreaterThan(0f);
    }
}
