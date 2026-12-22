package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import org.junit.jupiter.api.Test;

/** What a rectangle on the screen takes (F3-107). */
class BoxSelectTest {

    private static final BoundingBox CUBE = new BoundingBox(new Vector3(-0.5f, -0.5f, -0.5f),
            new Vector3(0.5f, 0.5f, 0.5f));

    /** Looks along -Z from the origin's height, 10 m away; 1000 x 1000 pixels. */
    private static BoxSelect box(float x1, float y1, float x2, float y2) {
        Matrix4 view = new Matrix4().setToLookAt(new Vector3(0f, 0f, 10f), new Vector3(), Vector3.Y);
        return new BoxSelect(new Matrix4().setToProjection(0.1f, 100f, 90f, 1f).mul(view), x1, y1, x2, y2, 1000f,
                1000f);
    }

    private static Matrix4 at(float x, float y, float z) {
        return new Matrix4().setToTranslation(x, y, z);
    }

    @Test
    void takesWhatItTouchesAndNothingElse() {
        BoxSelect right = box(990f, 990f, 520f, 10f);   // from corner to corner in any direction
        assertThat(right.touches(CUBE, at(3f, 0f, 0f))).isTrue();
        assertThat(right.touches(CUBE, at(0f, 0f, 0f))).as("its right side is in").isTrue();
        assertThat(right.touches(CUBE, at(-1f, 0f, 0f))).isFalse();
        assertThat(right.touches(CUBE, at(0f, 0f, 30f))).as("behind the camera").isFalse();
        assertThat(right.contains(new Vector3(1f, 0f, 0f))).isTrue();
        assertThat(right.contains(new Vector3(-1f, 0f, 0f))).isFalse();
    }

    @Test
    void aBoxInsideAnObjectTakesIt() {
        assertThat(box(498f, 498f, 502f, 502f).touches(CUBE, at(0f, 0f, 5f))).isTrue();
    }

    @Test
    void theEmptyCornerBesideASlantedBeamIsNotTheBeam() {
        BoundingBox beam = new BoundingBox(new Vector3(-6f, -0.1f, -0.1f), new Vector3(6f, 0.1f, 0.1f));
        Matrix4 slanted = new Matrix4().set(new Quaternion(Vector3.Z, 45f));
        assertThat(box(250f, 250f, 350f, 350f).touches(beam, slanted)).isFalse();
        assertThat(box(650f, 250f, 750f, 350f).touches(beam, slanted)).isTrue();
    }

    /** The spec's 100 ms, with much to spare: the maths of 5000 boxes. */
    @Test
    void fiveThousandAreQuick() {
        BoxSelect box = box(0f, 0f, 500f, 500f);
        int found = 0;
        long start = 0;
        for (int round = 0; round < 5; round++) {   // the last one counts
            start = System.nanoTime();
            for (int i = 0; i < 5000; i++) {
                found += box.touches(CUBE, at(i % 100 - 50f, i / 100 - 25f, -20f)) ? 1 : 0;
            }
        }
        assertThat(found).isPositive();
        assertThat((System.nanoTime() - start) / 1e6).isLessThan(100.0);
    }
}
