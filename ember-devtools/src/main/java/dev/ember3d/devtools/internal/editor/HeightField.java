package dev.ember3d.devtools.internal.editor;

/**
 * Heights that are being worked on (F3-114), finer than a file keeps them, so that a slow brush adds up. It lies over
 * a state, and holds only the parts that were asked for.
 */
final class HeightField {

    private static final int SIZE = TerrainState.SIZE;

    final TerrainState start;
    private TerrainState last;
    private final int across;
    private final float[][] parts;
    private final boolean[] dirty;

    HeightField(TerrainState start) {
        this.start = start;
        last = start;
        across = start.cellsX / SIZE + 1;
        parts = new float[across * (start.cellsZ / SIZE + 1)][];
        dirty = new boolean[parts.length];
    }

    /** A height; the numbers are brought inside. */
    float get(int x, int z) {
        int sx = Math.min(start.cellsX, Math.max(0, x));
        int sz = Math.min(start.cellsZ, Math.max(0, z));
        float[] part = parts[(sz >> 5) * across + (sx >> 5)];
        return part == null ? start.height(sx, sz) : part[(sz & SIZE - 1) * SIZE + (sx & SIZE - 1)];
    }

    /** Sets a height, brought into the terrain's range; outside of it nothing happens. */
    void set(int x, int z, float height) {
        if (!start.has(x, z)) {
            return;
        }
        int i = (z >> 5) * across + (x >> 5);
        if (parts[i] == null) {
            float[] part = new float[SIZE * SIZE];
            int x0 = x & -SIZE;
            int z0 = z & -SIZE;
            for (int k = 0; k < part.length; k++) {
                part[k] = start.height(x0 + k % SIZE, z0 + k / SIZE);
            }
            parts[i] = part;
        }
        parts[i][(z & SIZE - 1) * SIZE + (x & SIZE - 1)] = Math.max(start.low, Math.min(start.high, height));
        dirty[i] = true;
    }

    /** The state with the heights as they are now. */
    TerrainState done() {
        TerrainState.Painter out = last.paint();
        for (int i = 0; i < parts.length; i++) {
            if (!dirty[i]) {
                continue;
            }
            dirty[i] = false;
            int x0 = i % across * SIZE;
            int z0 = i / across * SIZE;
            for (int k = 0; k < SIZE * SIZE; k++) {
                int x = x0 + k % SIZE;
                int z = z0 + k / SIZE;
                if (start.has(x, z)) {
                    out.height(x, z, parts[i][k]);
                }
            }
        }
        last = out.done();
        return last;
    }
}
