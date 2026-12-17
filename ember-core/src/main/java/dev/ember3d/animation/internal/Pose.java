package dev.ember3d.animation.internal;

import dev.ember3d.assets.internal.ClipSet;
import dev.ember3d.assets.internal.ClipSet.Channel;
import dev.ember3d.assets.internal.ClipSet.Clip;

/**
 * Where every node of a skeleton is, against its parent (F3-067): sampled from a clip, mixed with another pose. The
 * arrays may be longer than the skeleton, so one pose serves several models. Only the constructor and {@link #size}
 * allocate.
 */
final class Pose {

    /** Above this cosine (about 11 degrees apart) two rotations are mixed straight, below it along the arc. */
    private static final float NEAR = 0.995f;

    float[] t = new float[0];
    float[] r = new float[0];
    float[] s = new float[0];

    /** Makes room for {@code nodes}. */
    Pose size(int nodes) {
        if (t.length < nodes * 3) {
            t = new float[nodes * 3];
            r = new float[nodes * 4];
            s = new float[nodes * 3];
        }
        return this;
    }

    void set(Pose other, int nodes) {
        size(nodes);
        System.arraycopy(other.t, 0, t, 0, nodes * 3);
        System.arraycopy(other.r, 0, r, 0, nodes * 4);
        System.arraycopy(other.s, 0, s, 0, nodes * 3);
    }

    /** The model's rest pose. */
    void rest(ClipSet set) {
        size(set.nodes);
        System.arraycopy(set.restTranslation, 0, t, 0, set.nodes * 3);
        System.arraycopy(set.restRotation, 0, r, 0, set.nodes * 4);
        System.arraycopy(set.restScale, 0, s, 0, set.nodes * 3);
    }

    /** The clip's pose at {@code time} (0 to its duration); what it does not move has the model's rest pose. */
    void sample(ClipSet set, Clip clip, float time) {
        rest(set);
        for (Channel c : clip.translations) {
            channel(c, time, t, c.node * 3);
        }
        for (Channel c : clip.rotations) {
            channel(c, time, r, c.node * 4);
        }
        for (Channel c : clip.scales) {
            channel(c, time, s, c.node * 3);
        }
    }

    /** One channel's value at {@code time}. */
    static void channel(Channel c, float time, float[] out, int o) {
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

    /** Moves this pose towards {@code other}: 0 leaves it, 1 makes it the other. {@code mask} (null: all) per node. */
    void mix(Pose other, float weight, float[] mask, int nodes) {
        for (int n = 0; n < nodes; n++) {
            float f = mask == null ? weight : weight * mask[n];
            if (f <= 0f) {
                continue;
            }
            int v = n * 3;
            int q = n * 4;
            if (f >= 1f) {
                System.arraycopy(other.t, v, t, v, 3);
                System.arraycopy(other.r, q, r, q, 4);
                System.arraycopy(other.s, v, s, v, 3);
                continue;
            }
            for (int i = v; i < v + 3; i++) {
                t[i] += (other.t[i] - t[i]) * f;
                s[i] += (other.s[i] - s[i]) * f;
            }
            mix(r, q, other.r, q, f, 0f, r, q);
        }
    }

    /**
     * A mix of two rotations along the shorter way, of unit length; straight when their cosine is at least
     * {@code near}, else along the arc at an even pace.
     */
    private static void mix(float[] a, int i, float[] b, int j, float f, float near, float[] out, int o) {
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
