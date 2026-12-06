package dev.ember3d.camera;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Input.Buttons;
import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.Test;

/** The orbit rig (F3-019, acceptance criterion 7), with real input events. */
class OrbitCameraTest {

    static final double FRAME = 1.0 / 60.0;

    final CameraHarness h = new CameraHarness();
    final OrbitCamera rig;

    OrbitCameraTest() {
        int camera = h.world.create();
        rig = h.world.add(camera, new OrbitCamera());
        rig.smoothing = 0f;
        h.world.addSystem(new OrbitCameraSystem(h.world, h.camera, h.time, h.input));
    }

    @Test
    void circlesTheFocusAtItsDistance() {
        rig.focus.set(1f, 2f, 3f);
        rig.yaw = 30f;
        h.frame(FRAME);

        assertThat(h.camera.position.dst(1f, 2f, 3f)).isCloseTo(12f, within(1e-4f));
        assertThat(h.lookedAt(12f).epsilonEquals(new Vector3(1f, 2f, 3f), 1e-4f)).isTrue();
    }

    @Test
    void dragTurnsYawAndPitchByThePixelsDragged() {
        h.frame(FRAME);
        h.source.touchDown(600, 300, 0, Buttons.LEFT);
        h.frame(FRAME);
        h.source.touchDragged(650, 280, 0);
        h.frame(FRAME);

        assertThat(rig.yaw).isCloseTo(-50f * 0.3f, within(1e-4f));
        assertThat(rig.pitch).isCloseTo(30f - 20f * 0.3f, within(1e-4f));
    }

    @Test
    void pitchAndDistanceStayInsideTheirLimits() {
        rig.pitch = 200f;
        rig.distance = 1000f;
        h.frame(FRAME);

        assertThat(rig.pitch).isEqualTo(85f);
        assertThat(rig.distance).isEqualTo(60f);
    }

    @Test
    void wheelAndPinchZoom() {
        h.frame(FRAME);
        h.source.scrolled(0f, 2f);
        h.frame(FRAME);
        assertThat(rig.distance).isCloseTo(12f * 1.15f * 1.15f, within(1e-3f));

        float before = rig.distance;
        h.source.touchDown(500, 300, 0, Buttons.LEFT);
        h.source.touchDown(700, 300, 1, Buttons.LEFT);
        h.frame(FRAME);
        h.source.touchDragged(400, 300, 0);
        h.source.touchDragged(800, 300, 1);   // fingers twice as far apart: half the distance
        h.frame(FRAME);
        assertThat(rig.distance).isCloseTo(before / 2f, within(1e-3f));
    }

    @Test
    void autoRotationPausesAfterInput() {
        rig.autoRotate = 30f;
        rig.autoRotatePause = 1f;
        h.frames(60, FRAME);
        assertThat(rig.yaw).isCloseTo(30f, within(0.6f));

        h.source.scrolled(0f, 1f);
        h.frame(FRAME);
        float afterInput = rig.yaw;
        h.frames(30, FRAME);   // half a second: still paused
        assertThat(rig.yaw).isEqualTo(afterInput);
        h.frames(60, FRAME);
        assertThat(rig.yaw).isGreaterThan(afterInput);
    }

    @Test
    void followsATarget() {
        int target = h.target(4f, 0f, -2f);
        rig.target = h.ref(target);
        rig.focusOffset.set(0f, 1f, 0f);
        h.frame(FRAME);

        assertThat(rig.focus.epsilonEquals(new Vector3(4f, 1f, -2f), 1e-5f)).isTrue();
    }
}
