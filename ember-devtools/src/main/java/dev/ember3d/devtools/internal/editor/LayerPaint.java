package dev.ember3d.devtools.internal.editor;

import dev.ember3d.terrain.TerrainData;

/**
 * How much of each layer shows, while it is being painted (F3-115): finer than a file keeps it, so that a slow brush
 * adds up. What a sample shows always comes to one.
 */
final class LayerPaint {

    static final int LAYERS = TerrainData.LAYERS;
    private static final int SIZE = TerrainState.SIZE;

    final TerrainState start;
    private TerrainState last;
    private final int across;
    private final float[][] parts;
    private final boolean[] dirty;

    LayerPaint(TerrainState start) {
        this.start = start;
        last = start;
        across = start.cellsX / SIZE + 1;
        parts = new float[across * (start.cellsZ / SIZE + 1)][];
        dirty = new boolean[parts.length];
    }

    private float[] part(int x, int z) {
        int i = (z >> 5) * across + (x >> 5);
        if (parts[i] == null) {
            float[] part = new float[SIZE * SIZE * LAYERS];
            for (int k = 0; k < SIZE * SIZE; k++) {
                int sx = (x & -SIZE) + k % SIZE;
                int sz = (z & -SIZE) + k / SIZE;
                for (int l = 0; l < LAYERS && start.has(sx, sz); l++) {
                    part[k * LAYERS + l] = start.weight(sx, sz, l) / 255f;
                }
            }
            parts[i] = part;
        }
        return parts[i];
    }

    private static int in(int x, int z) {
        return ((z & SIZE - 1) * SIZE + (x & SIZE - 1)) * LAYERS;
    }

    /** What shows of a layer, 0 to 1. */
    float get(int x, int z, int layer) {
        return part(x, z)[in(x, z) + layer];
    }

    /** Goes a part of the way to other shares, which come to one. */
    private void toward(int x, int z, float[] to, float k) {
        float[] part = part(x, z);
        int at = in(x, z);
        for (int l = 0; l < LAYERS; l++) {
            part[at + l] += (to[l] - part[at + l]) * k;
        }
        dirty[(z >> 5) * across + (x >> 5)] = true;
    }

    /**
     * Paints a layer.
     *
     * @param part 0 to 1, how much of the way it goes in the brush's middle
     * @param noise 0 to 1, how ragged its edge is
     */
    void paint(HeightBrush brush, float x, float z, int layer, float part, float noise) {
        float[] to = new float[LAYERS];
        to[layer] = 1f;
        brush.each(start, x, z, (ix, iz, w) -> toward(ix, iz, to, ragged(ix, iz, w, noise) * part));
    }

    /** Takes a layer away; the others there fill its place, the first one if there are none. */
    void takeAway(HeightBrush brush, float x, float z, int layer, float part, float noise) {
        float[] to = new float[LAYERS];
        brush.each(start, x, z, (ix, iz, w) -> {
            float its = get(ix, iz, layer);
            float rest = 1f - its;
            for (int l = 0; l < LAYERS; l++) {
                to[l] = l == layer ? 0f : rest > 0.004f ? get(ix, iz, l) / rest : l == (layer == 0 ? 1 : 0) ? 1f : 0f;
            }
            toward(ix, iz, to, ragged(ix, iz, w, noise) * part);
        });
    }

    /** Paints what the rules say. */
    void byRules(HeightBrush brush, float x, float z, LayerRules rules, float part, float noise) {
        float[] to = new float[LAYERS];
        brush.each(start, x, z, (ix, iz, w) -> {
            rules.at(ix, iz, to);
            toward(ix, iz, to, ragged(ix, iz, w, noise) * part);
        });
    }

    /** Lets the layers run into each other. */
    void smooth(HeightBrush brush, float x, float z, float part) {
        float s = start.spacing;
        int x0 = (int) Math.floor((x - brush.radius()) / s) - 1;
        int z0 = (int) Math.floor((z - brush.radius()) / s) - 1;
        int side = (int) Math.ceil(2f * brush.radius() / s) + 4;
        float[] was = new float[side * side * LAYERS];
        for (int i = 0; i < side * side; i++) {
            int sx = Math.min(start.cellsX, Math.max(0, x0 + i % side));
            int sz = Math.min(start.cellsZ, Math.max(0, z0 + i / side));
            System.arraycopy(part(sx, sz), in(sx, sz), was, i * LAYERS, LAYERS);
        }
        float[] to = new float[LAYERS];
        brush.each(start, x, z, (ix, iz, w) -> {
            int i = (iz - z0) * side + ix - x0;
            for (int l = 0; l < LAYERS; l++) {
                to[l] = (was[(i - 1) * LAYERS + l] + was[(i + 1) * LAYERS + l] + was[(i - side) * LAYERS + l]
                        + was[(i + side) * LAYERS + l]) / 4f;
            }
            toward(ix, iz, to, w * part);
        });
    }

    private float ragged(int x, int z, float w, float noise) {
        if (noise <= 0f || w <= 0f) {
            return w;
        }
        float at = start.spacing / 2.5f;
        return Math.max(0f, Math.min(1f, w + noise * 4f * w * (1f - w) * 1.6f * Bumps.at(x * at, z * at, 3, 2)));
    }

    TerrainState done() {
        TerrainState.Painter out = last.paint();
        float[] w = new float[LAYERS];
        for (int i = 0; i < parts.length; i++) {
            if (!dirty[i]) {
                continue;
            }
            dirty[i] = false;
            for (int k = 0; k < SIZE * SIZE; k++) {
                int x = i % across * SIZE + k % SIZE;
                int z = i / across * SIZE + k / SIZE;
                if (start.has(x, z)) {
                    System.arraycopy(parts[i], k * LAYERS, w, 0, LAYERS);
                    out.weights(x, z, w);
                }
            }
        }
        last = out.done();
        return last;
    }
}
