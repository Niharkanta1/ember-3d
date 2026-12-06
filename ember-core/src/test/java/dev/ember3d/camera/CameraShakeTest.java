package dev.ember3d.camera;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.Test;

/** Trauma shake (F3-019, acceptance criterion 8). */
class CameraShakeTest {

    static final double FRAME = 1.0 / 60.0;

    final CameraHarness h = new CameraHarness();
    final CameraShake shake = new CameraShake();
    final TopDownCamera rig = new TopDownCamera();

    CameraShakeTest() {
        int camera = h.world.create();
        h.world.add(camera, rig);
        h.world.add(camera, shake);
        h.world.addSystem(new TopDownCameraSystem(h.world, h.camera, h.time));
    }

    @Test
    void traumaIsClampedAndDecays() {
        shake.addTrauma(0.7f);
        shake.addTrauma(0.7f);
        assertThat(shake.trauma()).isEqualTo(1f);

        h.frames(30, FRAME);   // half a second at 1.5 per second
        assertThat(shake.trauma()).isCloseTo(0.25f, within(0.02f));
        h.frames(30, FRAME);
        assertThat(shake.trauma()).isZero();
    }

    @Test
    void noTraumaNoOffset() {
        h.frame(FRAME);
        Vector3 still = new Vector3(h.camera.position);
        h.frame(FRAME);
        assertThat(h.camera.position).isEqualTo(still);
        assertThat(h.camera.up.dot(Vector3.Y)).isGreaterThan(0f);
    }

    @Test
    void offsetAndRollStayInsideTheirLimitsAndMoveSmoothly() {
        shake.decay = 0f;
        shake.maxOffset = 0.5f;
        shake.maxRoll = 10f;
        shake.addTrauma(1f);
        h.frame(FRAME);
        Vector3 rest = new Vector3();
        Vector3 previous = new Vector3();
        float largest = 0f;
        float largestStep = 0f;
        for (int i = 0; i < 600; i++) {
            previous.set(h.camera.position);
            h.frame(FRAME);
            rest.set(rig.focus).mulAdd(h.camera.direction, -rig.distance);
            largest = Math.max(largest, h.camera.position.dst(rest));
            largestStep = Math.max(largestStep, h.camera.position.dst(previous));
        }
        assertThat(largest).isGreaterThan(0.1f).isLessThanOrEqualTo(0.5f * (float) Math.sqrt(2) + 1e-4f);
        // At 12 Hz, the noise moves at most 2π·12·max/60 per frame on each axis (the second sine is half as strong
        // but 1.73 times as fast).
        float perAxis = (float) (2 * Math.PI * 12 * 0.5 / 60 * (1 + 0.5 * 1.73) / 1.5);
        assertThat(largestStep).isLessThan(perAxis * (float) Math.sqrt(2) + 1e-3f);
    }
}
