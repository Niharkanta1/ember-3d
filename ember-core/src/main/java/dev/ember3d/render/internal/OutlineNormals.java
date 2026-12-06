package dev.ember3d.render.internal;

import java.util.HashMap;
import java.util.Map;

/**
 * Averaged outline normals (F3-015): every vertex's normal becomes the normalised sum of the normals of all vertices
 * at the same position, so an inverted hull pushed out along them stays closed at hard edges. Positions are equal when
 * they round to the same tenth of a millimetre. Works on interleaved vertex arrays; allocates while it runs (once per
 * mesh, at first use).
 */
final class OutlineNormals {

    /** Positions closer than this (metres) count as one. */
    static final float WELD = 0.0001f;

    private record Key(long x, long y, long z) {
    }

    private OutlineNormals() {
    }

    /**
     * Replaces the normals of {@code count} vertices in {@code v} ({@code stride} floats each; position and normal at
     * the given float offsets) with their averaged outline normals. A sum of length 0 keeps the vertex's own normal.
     */
    static void average(float[] v, int count, int stride, int position, int normal) {
        Map<Key, float[]> sums = new HashMap<>(Math.max(16, count));
        Key[] keys = new Key[count];
        for (int i = 0; i < count; i++) {
            int o = i * stride;
            Key k = new Key(Math.round(v[o + position] / WELD), Math.round(v[o + position + 1] / WELD),
                    Math.round(v[o + position + 2] / WELD));
            keys[i] = k;
            float[] sum = sums.computeIfAbsent(k, key -> new float[3]);
            sum[0] += v[o + normal];
            sum[1] += v[o + normal + 1];
            sum[2] += v[o + normal + 2];
        }
        for (int i = 0; i < count; i++) {
            float[] sum = sums.get(keys[i]);
            float len = (float) Math.sqrt(sum[0] * sum[0] + sum[1] * sum[1] + sum[2] * sum[2]);
            if (len < 1e-6f) {
                continue;
            }
            int o = i * stride + normal;
            v[o] = sum[0] / len;
            v[o + 1] = sum[1] / len;
            v[o + 2] = sum[2] / len;
        }
    }
}
