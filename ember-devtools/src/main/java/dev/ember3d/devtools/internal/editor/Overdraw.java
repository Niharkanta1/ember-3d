package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.Matrix4;
import java.util.Arrays;

/** How often each part of the picture is drawn over by an effect (F3-122), told from the corners of its quads. */
final class Overdraw {

    static final int WIDE = 48;
    static final int HIGH = 27;

    final int[] layers = new int[WIDE * HIGH];
    private final float[] x = new float[4];
    private final float[] y = new float[4];
    private int all;
    private int most;

    /** @param corners four of each quad, x, y and z */
    void count(float[] corners, int quads, Camera camera) {
        Arrays.fill(layers, 0);
        all = most = 0;
        float[] m = camera.combined.val;
        for (int q = 0; q < quads; q++) {
            boolean seen = true;
            for (int c = 0; c < 4; c++) {
                int o = q * 12 + c * 3;
                float wx = corners[o];
                float wy = corners[o + 1];
                float wz = corners[o + 2];
                float w = wx * m[Matrix4.M30] + wy * m[Matrix4.M31] + wz * m[Matrix4.M32] + m[Matrix4.M33];
                if (w <= 1e-3f) {
                    seen = false;   // partly behind the camera: left out
                    break;
                }
                x[c] = ((wx * m[Matrix4.M00] + wy * m[Matrix4.M01] + wz * m[Matrix4.M02] + m[Matrix4.M03]) / w + 1f)
                        * WIDE / 2f;
                y[c] = (1f - (wx * m[Matrix4.M10] + wy * m[Matrix4.M11] + wz * m[Matrix4.M12] + m[Matrix4.M13]) / w)
                        * HIGH / 2f;
            }
            if (seen) {
                quad();
            }
        }
    }

    private void quad() {
        int x0 = Math.max(0, (int) Math.floor(Math.min(Math.min(x[0], x[1]), Math.min(x[2], x[3]))));
        int x1 = Math.min(WIDE - 1, (int) Math.floor(Math.max(Math.max(x[0], x[1]), Math.max(x[2], x[3]))));
        int y0 = Math.max(0, (int) Math.floor(Math.min(Math.min(y[0], y[1]), Math.min(y[2], y[3]))));
        int y1 = Math.min(HIGH - 1, (int) Math.floor(Math.max(Math.max(y[0], y[1]), Math.max(y[2], y[3]))));
        for (int j = y0; j <= y1; j++) {
            for (int i = x0; i <= x1; i++) {
                if (inside(i + 0.5f, j + 0.5f)) {
                    int n = ++layers[j * WIDE + i];
                    all++;
                    most = Math.max(most, n);
                }
            }
        }
    }

    private boolean inside(float px, float py) {
        int left = 0;
        int right = 0;
        for (int a = 0; a < 4; a++) {
            int b = (a + 1) % 4;
            float side = (x[b] - x[a]) * (py - y[a]) - (y[b] - y[a]) * (px - x[a]);
            left += side >= 0f ? 1 : 0;
            right += side <= 0f ? 1 : 0;
        }
        return left == 4 || right == 4;
    }

    /** How often the whole picture would be drawn over with the same work. */
    float screens() {
        return all / (float) (WIDE * HIGH);
    }

    int most() {
        return most;
    }
}
