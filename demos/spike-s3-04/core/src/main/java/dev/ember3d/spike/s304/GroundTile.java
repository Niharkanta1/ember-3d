package dev.ember3d.spike.s304;

/**
 * One area of generated ground as F3-078 makes it: 65 x 65 heights 0.5 m apart (32 m), from integer value noise with
 * terraces, so that slopes are walkable or are cliffs.
 */
final class GroundTile {

    static final int SAMPLES = 65;
    static final float SPACING = 0.5f;

    private GroundTile() {
    }

    static Geometry build(int seed, float x0, float z0) {
        float[] heights = new float[SAMPLES * SAMPLES];
        for (int z = 0; z < SAMPLES; z++) {
            for (int x = 0; x < SAMPLES; x++) {
                float wx = x0 + x * SPACING, wz = z0 + z * SPACING;
                float h = noise(seed, wx / 12f, wz / 12f) * 6f + noise(seed + 1, wx / 5f, wz / 5f) * 1.5f;
                float terrace = (float) Math.floor(h / 1.5f) * 1.5f;
                float within = (h - terrace) / 1.5f;
                heights[z * SAMPLES + x] = terrace + Math.max(0f, within - 0.6f) / 0.4f * 1.5f;
            }
        }
        Geometry g = new Geometry();
        g.heights(x0, z0, SPACING, SAMPLES, heights);
        return g;
    }

    /** Value noise in 0..1 from an integer hash of the lattice corners, smoothed. */
    private static float noise(int seed, float x, float z) {
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        float fx = x - ix, fz = z - iz;
        fx = fx * fx * (3f - 2f * fx);
        fz = fz * fz * (3f - 2f * fz);
        float a = hash(seed, ix, iz), b = hash(seed, ix + 1, iz);
        float c = hash(seed, ix, iz + 1), d = hash(seed, ix + 1, iz + 1);
        return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fz;
    }

    private static float hash(int seed, int x, int z) {
        int h = seed * 374761393 + x * 668265263 + z * 2147483647;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xFFFF) / 65535f;
    }
}
