package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;

/** A rectangle on the screen that takes what it touches (F3-107): boxes of models and points. */
final class BoxSelect {

    private final Matrix4 combined;
    private final float left;
    private final float right;
    private final float bottom;
    private final float top;

    private final Matrix4 all = new Matrix4();
    private final float[] x = new float[8];
    private final float[] y = new float[8];
    private final float[] w = new float[8];

    /**
     * Two opposite corners in pixels from the view's upper left corner, in any order.
     *
     * @param combined the camera's projection and view
     */
    BoxSelect(Matrix4 combined, float x1, float y1, float x2, float y2, float width, float height) {
        this.combined = combined;
        left = 2f * Math.min(x1, x2) / width - 1f;
        right = 2f * Math.max(x1, x2) / width - 1f;
        top = 1f - 2f * Math.min(y1, y2) / height;
        bottom = 1f - 2f * Math.max(y1, y2) / height;
    }

    boolean contains(Vector3 point) {
        return touches(new BoundingBox(point, point), null);
    }

    /** @param pose where the box is, or null for one that is given in the world */
    boolean touches(BoundingBox box, Matrix4 pose) {
        all.set(combined);
        if (pose != null) {
            all.mul(pose);
        }
        float[] m = all.val;
        boolean inFront = true;
        for (int i = 0; i < 8; i++) {
            float px = (i & 1) == 0 ? box.min.x : box.max.x;
            float py = (i & 2) == 0 ? box.min.y : box.max.y;
            float pz = (i & 4) == 0 ? box.min.z : box.max.z;
            x[i] = m[Matrix4.M00] * px + m[Matrix4.M01] * py + m[Matrix4.M02] * pz + m[Matrix4.M03];
            y[i] = m[Matrix4.M10] * px + m[Matrix4.M11] * py + m[Matrix4.M12] * pz + m[Matrix4.M13];
            w[i] = m[Matrix4.M30] * px + m[Matrix4.M31] * py + m[Matrix4.M32] * pz + m[Matrix4.M33];
            inFront &= w[i] > 1e-4f;
        }
        // Whether all corners are beyond one side; this also holds for a box that is partly behind the camera.
        boolean beyondLeft = true;
        boolean beyondRight = true;
        boolean below = true;
        boolean above = true;
        boolean behind = true;
        for (int i = 0; i < 8; i++) {
            beyondLeft &= x[i] < left * w[i];
            beyondRight &= x[i] > right * w[i];
            below &= y[i] < bottom * w[i];
            above &= y[i] > top * w[i];
            behind &= w[i] <= 1e-4f;
        }
        if (beyondLeft || beyondRight || below || above || behind) {
            return false;
        }
        return !inFront || !separated();
    }

    /** Whether a line along an edge of the box on the screen has the box and the rectangle on different sides. */
    private boolean separated() {
        for (int i = 0; i < 8; i++) {
            x[i] /= w[i];
            y[i] /= w[i];
        }
        for (int i = 0; i < 8; i++) {
            for (int bit = 1; bit < 8; bit <<= 1) {
                if ((i & bit) == 0 && separated(y[i] - y[i | bit], x[i | bit] - x[i])) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean separated(float nx, float ny) {
        float least = Float.MAX_VALUE;
        float most = -Float.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            float at = x[i] * nx + y[i] * ny;
            least = Math.min(least, at);
            most = Math.max(most, at);
        }
        float low = Math.min(left * nx, right * nx) + Math.min(bottom * ny, top * ny);
        float high = Math.max(left * nx, right * nx) + Math.max(bottom * ny, top * ny);
        return most < low || least > high;
    }
}
