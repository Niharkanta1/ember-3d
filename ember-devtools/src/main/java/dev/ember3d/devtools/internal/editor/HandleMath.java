package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;

/**
 * Position, rotation and scale to a matrix and back, for the handles (F3-055). {@code Matrix4.getRotation} and
 * {@code getScale} measure rows, which is wrong for a turned, unevenly scaled thing (F3-037), so columns are used here.
 */
final class HandleMath {

    private HandleMath() {
    }

    /** Writes the matrix's parts into the outputs. The scale is never negative. */
    static void decompose(Matrix4 m, Vector3 position, Quaternion rotation, Vector3 scale) {
        float[] v = m.val;
        position.set(v[Matrix4.M03], v[Matrix4.M13], v[Matrix4.M23]);
        scale.set(Vector3.len(v[Matrix4.M00], v[Matrix4.M10], v[Matrix4.M20]),
                Vector3.len(v[Matrix4.M01], v[Matrix4.M11], v[Matrix4.M21]),
                Vector3.len(v[Matrix4.M02], v[Matrix4.M12], v[Matrix4.M22]));
        float x = scale.x == 0f ? 1f : 1f / scale.x;
        float y = scale.y == 0f ? 1f : 1f / scale.y;
        float z = scale.z == 0f ? 1f : 1f / scale.z;
        rotation.setFromAxes(false,
                v[Matrix4.M00] * x, v[Matrix4.M01] * y, v[Matrix4.M02] * z,
                v[Matrix4.M10] * x, v[Matrix4.M11] * y, v[Matrix4.M12] * z,
                v[Matrix4.M20] * x, v[Matrix4.M21] * y, v[Matrix4.M22] * z).nor();
    }

    /**
     * Puts a snapped turn on its exact step. The handles add up small rotations while dragging, which leaves a 45 degree
     * turn at 45.03; repeated turns would drift. Turns about another axis than X, Y or Z, of the world or of the thing
     * itself, stay as they are.
     *
     * @param from the rotation when the drag began
     * @param turned the rotation now; changed to the exact one
     * @param step the snap step, in degrees
     */
    static void snapTurn(Quaternion from, Quaternion turned, float step) {
        Quaternion back = new Quaternion(from).conjugate();
        Quaternion delta = new Quaternion(turned).mul(back);
        if (snapDelta(delta, step)) {
            turned.set(delta.mul(from)).nor();
            return;
        }
        delta.set(back).mul(turned);
        if (snapDelta(delta, step)) {
            turned.set(from).mul(delta).nor();
        }
    }

    /** Rounds a turn about X, Y or Z to the step if it is already close to it. Returns whether it did. */
    private static boolean snapDelta(Quaternion q, float step) {
        double length = Math.sqrt(q.x * q.x + q.y * q.y + q.z * q.z);
        double angle = Math.toDegrees(2 * Math.atan2(length, q.w));
        double snapped = step <= 0f ? angle : Math.round(angle / step) * (double) step;
        if (step <= 0f || Math.abs(angle - snapped) > 0.5) {
            return false;
        }
        if (snapped == 0) {
            q.idt();
            return true;
        }
        double largest = Math.max(Math.abs(q.x), Math.max(Math.abs(q.y), Math.abs(q.z)));
        if (largest < 0.9999 * length) {
            return false;
        }
        double half = Math.toRadians(snapped) / 2;
        float sin = (float) Math.sin(half);
        q.set(Math.abs(q.x) == largest ? Math.copySign(sin, q.x) : 0f, Math.abs(q.y) == largest ? Math.copySign(sin, q.y) : 0f,
                Math.abs(q.z) == largest ? Math.copySign(sin, q.z) : 0f, (float) Math.cos(half));
        return true;
    }
}
