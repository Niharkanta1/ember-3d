package dev.ember3d.devtools.internal.editor;

/** Smooth random hills between -1 and 1, the same for a seed on every computer (F3-114). */
final class Bumps {

    private Bumps() {
    }

    /** Several sizes added, each half as wide and as high as the one before. */
    static float at(float x, float z, int seed, int sizes) {
        float sum = 0f;
        float all = 0f;
        float part = 1f;
        for (int i = 0; i < sizes; i++) {
            sum += part * one(x, z, seed + i * 7919);
            all += part;
            part *= 0.5f;
            x = x * 2f + 17.3f;
            z = z * 2f + 9.1f;
        }
        return sum / all;
    }

    /** Sharp crests between 0 and 1, as of mountains. */
    static float crests(float x, float z, int seed, int sizes) {
        float sum = 0f;
        float all = 0f;
        float part = 1f;
        for (int i = 0; i < sizes; i++) {
            float n = 1f - Math.abs(one(x, z, seed + i * 7919));
            sum += part * n * n;
            all += part;
            part *= 0.5f;
            x = x * 2f + 17.3f;
            z = z * 2f + 9.1f;
        }
        return sum / all;
    }

    /** Slopes at whole numbers, eased between them. */
    private static float one(float x, float z, int seed) {
        int x0 = (int) Math.floor(x);
        int z0 = (int) Math.floor(z);
        float fx = x - x0;
        float fz = z - z0;
        float u = fx * fx * fx * (fx * (fx * 6f - 15f) + 10f);
        float v = fz * fz * fz * (fz * (fz * 6f - 15f) + 10f);
        float a = slope(x0, z0, seed, fx, fz);
        float b = slope(x0 + 1, z0, seed, fx - 1f, fz);
        float c = slope(x0, z0 + 1, seed, fx, fz - 1f);
        float d = slope(x0 + 1, z0 + 1, seed, fx - 1f, fz - 1f);
        float n = (a + (b - a) * u) * (1f - v) + (c + (d - c) * u) * v;
        return Math.max(-1f, Math.min(1f, n * 1.5f));
    }

    private static float slope(int x, int z, int seed, float fx, float fz) {
        int h = hash(x, z, seed);
        float gx = (h & 0xffff) / 32_767.5f - 1f;
        float gz = (h >>> 16) / 32_767.5f - 1f;
        return gx * fx + gz * fz;
    }

    static int hash(int x, int z, int seed) {
        int h = x * 0x27d4eb2d ^ z * 0x165667b1 ^ seed * 0x9e3779b1;
        h = (h ^ h >>> 15) * 0x85ebca6b;
        h = (h ^ h >>> 13) * 0xc2b2ae35;
        return h ^ h >>> 16;
    }
}
