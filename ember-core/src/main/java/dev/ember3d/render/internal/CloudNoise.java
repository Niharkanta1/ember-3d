package dev.ember3d.render.internal;

import java.util.Arrays;

/**
 * The noise of clouds in the sky and in fog (F3-166): a square that goes on at its edges, whose values are all equally
 * often there, so that "0.4 covered" covers 0.4 of the sky. Without OpenGL.
 */
final class CloudNoise {

    static final int SIZE = 256;
    private static final int OCTAVES = 5;
    /** Lumps from side to side in the coarsest layer. */
    static final int LUMPS = 4;

    private CloudNoise() {
    }

    /** A value for each point, row by row, from 0 to 1. */
    static float[] make(int seed) {
        float[] sum = new float[SIZE * SIZE];
        float share = 1f;
        for (int o = 0; o < OCTAVES; o++) {
            int cells = LUMPS << o;
            float step = (float) cells / SIZE;
            for (int y = 0; y < SIZE; y++) {
                for (int x = 0; x < SIZE; x++) {
                    sum[y * SIZE + x] += share * at(seed + o * 101, x * step, y * step, cells);
                }
            }
            share *= 0.5f;
        }
        long[] order = new long[sum.length];   // the value above, its place below
        for (int i = 0; i < sum.length; i++) {
            order[i] = (long) (sum[i] * 1e6f) << 32 | i;
        }
        Arrays.sort(order);
        for (int rank = 0; rank < order.length; rank++) {
            sum[(int) order[rank]] = (rank + 0.5f) / order.length;
        }
        return sum;
    }

    private static float at(int seed, float x, float y, int cells) {
        int i = (int) x;
        int j = (int) y;
        float u = smooth(x - i);
        float v = smooth(y - j);
        float low = random(seed, i, j, cells) * (1f - u) + random(seed, i + 1, j, cells) * u;
        float high = random(seed, i, j + 1, cells) * (1f - u) + random(seed, i + 1, j + 1, cells) * u;
        return low * (1f - v) + high * v;
    }

    private static float smooth(float t) {
        return t * t * t * (t * (t * 6f - 15f) + 10f);
    }

    private static float random(int seed, int x, int y, int cells) {
        long h = (x % cells) * 0x9E3779B97F4A7C15L + (y % cells) * 0xC2B2AE3D27D4EB4FL + seed * 0x165667B19E3779F9L;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return (h >>> 40) / (float) (1 << 24);
    }
}
