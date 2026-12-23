package dev.ember3d.assets.internal;

import dev.ember3d.assets.internal.ClipSet.Channel;

/** What a clip's channel says at a time (F3-067): for characters, and for clips that are baked (F3-143). */
public final class ClipSampling {

    /** Above this cosine (about 11 degrees apart) two rotations are mixed straight, below it along the arc. */
    private static final float NEAR = 0.995f;

    private ClipSampling() {
    }

    /** One channel's value at {@code time}. */
    public static void channel(Channel c, float time, float[] out, int o) {
        float[] times = c.times;
        int k = 0;   // the last key at or before the time
        int high = times.length - 1;
        while (k < high) {
            int middle = (k + high + 1) >>> 1;
            if (times[middle] <= time) {
                k = middle;
            } else {
                high = middle - 1;
            }
        }
        int n = c.size;
        if (c.step || k + 1 >= times.length || time <= times[k]) {
            System.arraycopy(c.keys, c.cubic ? k * n * 3 + n : k * n, out, o, n);
            return;
        }
        float gap = times[k + 1] - times[k];
        float f = (time - times[k]) / gap;
        if (c.cubic) {
            cubic(c.keys, k * n * 3, n, f, gap, out, o);
        } else if (n == 4) {
            mix(c.keys, k * 4, c.keys, k * 4 + 4, f, NEAR, out, o);
        } else {
            float[] keys = c.keys;
            int a = k * 3;
            out[o] = keys[a] + (keys[a + 3] - keys[a]) * f;
            out[o + 1] = keys[a + 1] + (keys[a + 4] - keys[a + 1]) * f;
            out[o + 2] = keys[a + 2] + (keys[a + 5] - keys[a + 2]) * f;
        }
    }

    /** glTF's cubic spline between two keys of (tangent in, value, tangent out). */
    private static void cubic(float[] keys, int a, int n, float f, float gap, float[] out, int o) {
        float f2 = f * f;
        float f3 = f2 * f;
        float p0 = 2f * f3 - 3f * f2 + 1f;
        float m0 = (f3 - 2f * f2 + f) * gap;
        float p1 = 3f * f2 - 2f * f3;
        float m1 = (f3 - f2) * gap;
        float length = 0f;
        for (int i = 0; i < n; i++) {
            float v = keys[a + n + i] * p0 + keys[a + n * 2 + i] * m0 + keys[a + n * 4 + i] * p1
                    + keys[a + n * 3 + i] * m1;
            out[o + i] = v;
            length += v * v;
        }
        if (n == 4) {
            float l = 1f / (float) Math.sqrt(length);
            for (int i = 0; i < 4; i++) {
                out[o + i] *= l;
            }
        }
    }

    /**
     * A mix of two rotations along the shorter way, of unit length; straight when their cosine is at least
     * {@code near}, else along the arc at an even pace.
     */
    public static void mix(float[] a, int i, float[] b, int j, float f, float near, float[] out, int o) {
        float dot = a[i] * b[j] + a[i + 1] * b[j + 1] + a[i + 2] * b[j + 2] + a[i + 3] * b[j + 3];
        float e = 1f - f;
        float g = f;
        float cosine = Math.abs(dot);
        if (cosine < near) {
            double angle = Math.acos(cosine);
            double sin = Math.sin(angle);
            e = (float) (Math.sin(e * angle) / sin);
            g = (float) (Math.sin(f * angle) / sin);
        }
        g = dot < 0f ? -g : g;
        float x = a[i] * e + b[j] * g;
        float y = a[i + 1] * e + b[j + 1] * g;
        float z = a[i + 2] * e + b[j + 2] * g;
        float w = a[i + 3] * e + b[j + 3] * g;
        float l = 1f / (float) Math.sqrt(x * x + y * y + z * z + w * w);
        out[o] = x * l;
        out[o + 1] = y * l;
        out[o + 2] = z * l;
        out[o + 3] = w * l;
    }
}
