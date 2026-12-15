package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.Test;

/** Matrix to position, rotation and scale (F3-055). */
class HandleMathTest {

    @Test
    void turnedAndUnevenlyScaledPosesComeBack() {
        float[][] angles = {{0f, 0f, 0f}, {90f, 0f, 0f}, {37f, 20f, -65f}, {180f, 0f, 0f}, {-120f, 80f, 10f}};
        for (float[] a : angles) {
            Vector3 position = new Vector3(3f, -1f, 12.5f);
            Quaternion rotation = new Quaternion().setEulerAngles(a[0], a[1], a[2]);
            Vector3 scale = new Vector3(4f, 0.5f, 1.5f);
            Vector3 p = new Vector3();
            Quaternion q = new Quaternion();
            Vector3 s = new Vector3();

            HandleMath.decompose(new Matrix4(position, rotation, scale), p, q, s);

            assertThat(p).isEqualTo(position);
            assertThat(s.epsilonEquals(scale, 1e-4f)).as("scale " + s).isTrue();
            assertThat(Math.abs(q.dot(rotation))).as("same rotation").isGreaterThan(0.99999f);
        }
    }

    @Test
    void aFlatThingGivesNoBrokenNumbers() {
        Quaternion q = new Quaternion();
        Vector3 s = new Vector3();
        HandleMath.decompose(new Matrix4().setToScaling(1f, 0f, 1f), new Vector3(), q, s);
        assertThat(s.y).isZero();
        assertThat(Float.isFinite(q.x + q.y + q.z + q.w)).isTrue();
    }

    @Test
    void aSnappedTurnIsExactAndDoesNotDrift() {
        Quaternion from = new Quaternion().setEulerAngles(20f, 30f, 0f);
        Quaternion world = new Quaternion(Vector3.Y, 45.03f).mul(from);
        HandleMath.snapTurn(from, world, 15f);
        assertThat(difference(world, new Quaternion(Vector3.Y, 45f).mul(from))).as("world axis").isLessThan(1e-6f);

        Quaternion local = new Quaternion(from).mul(new Quaternion(Vector3.X, -90.04f));
        HandleMath.snapTurn(from, local, 15f);
        assertThat(difference(local, new Quaternion(from).mul(new Quaternion(Vector3.X, -90f)))).as("own axis").isLessThan(1e-6f);

        Quaternion q = new Quaternion();
        for (int i = 0; i < 8; i++) {
            Quaternion next = new Quaternion(Vector3.Y, 45.03f).mul(q);
            HandleMath.snapTurn(q, next, 15f);
            q.set(next);
        }
        assertThat(difference(q, new Quaternion())).as("all the way round").isLessThan(1e-6f);
    }

    @Test
    void aTurnAboutAnotherAxisOrBetweenStepsIsLeftAlone() {
        Quaternion from = new Quaternion();
        Quaternion tilted = new Quaternion(new Vector3(1f, 1f, 0f).nor(), 45.03f);
        Quaternion between = new Quaternion(Vector3.Y, 52f);
        Quaternion a = new Quaternion(tilted);
        Quaternion b = new Quaternion(between);
        HandleMath.snapTurn(from, a, 15f);
        HandleMath.snapTurn(from, b, 15f);
        assertThat(a).isEqualTo(tilted);
        assertThat(b).isEqualTo(between);
    }

    /** The largest difference of one part; 0.03 degrees give about 2e-4, which a dot product would not show. */
    private static float difference(Quaternion a, Quaternion b) {
        float sign = Math.signum(a.dot(b));   // q and -q are the same rotation
        return Math.max(Math.max(Math.abs(a.x - sign * b.x), Math.abs(a.y - sign * b.y)),
                Math.max(Math.abs(a.z - sign * b.z), Math.abs(a.w - sign * b.w)));
    }
}
