package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.terrain.TerrainData;

/**
 * An open terrain at one moment (F3-114): its settings and its samples, in blocks that states share where nothing is
 * different, so that a step of a large terrain holds only what it changed. Never changed; {@link #paint} makes others.
 */
final class TerrainState {

    /** Samples along a block. */
    static final int SIZE = 32;
    private static final int STEPS = 65_535;

    private record Block(short[] heights, byte[] weights, boolean[] holes) {
    }

    /** Samples from (x0, z0) to (x1, z1), both with it. */
    interface Area {
        void at(int x0, int z0, int x1, int z1);
    }

    final int cellsX;
    final int cellsZ;
    final float spacing;
    final float low;
    final float high;
    /** What the settings file says. Not to be changed. */
    final JsonValue settings;
    private final int across;
    private final Block[] blocks;

    private TerrainState(TerrainState like, JsonValue settings, Block[] blocks) {
        cellsX = like.cellsX;
        cellsZ = like.cellsZ;
        spacing = like.spacing;
        low = like.low;
        high = like.high;
        across = like.across;
        this.settings = settings;
        this.blocks = blocks;
    }

    TerrainState(TerrainData data, JsonValue settings) {
        cellsX = data.cellsX();
        cellsZ = data.cellsZ();
        spacing = data.spacing();
        low = data.low();
        high = data.high();
        this.settings = settings;
        across = cellsX / SIZE + 1;
        blocks = new Block[across * (cellsZ / SIZE + 1)];
        for (int i = 0; i < blocks.length; i++) {
            Block b = new Block(new short[SIZE * SIZE], new byte[SIZE * SIZE * TerrainData.LAYERS],
                    new boolean[SIZE * SIZE]);
            blocks[i] = b;
            int x0 = i % across * SIZE;
            int z0 = i / across * SIZE;
            for (int z = z0; z <= Math.min(cellsZ, z0 + SIZE - 1); z++) {
                for (int x = x0; x <= Math.min(cellsX, x0 + SIZE - 1); x++) {
                    int at = in(x, z);
                    b.heights[at] = (short) raw(data.height(x, z));
                    b.holes[at] = data.hole(x, z);
                    for (int l = 0; l < TerrainData.LAYERS; l++) {
                        b.weights[at * TerrainData.LAYERS + l] = (byte) data.weight(x, z, l);
                    }
                }
            }
        }
    }

    private static int in(int x, int z) {
        return (z & SIZE - 1) * SIZE + (x & SIZE - 1);
    }

    private int block(int x, int z) {
        return (z >> 5) * across + (x >> 5);
    }

    private int raw(float height) {
        return Math.min(STEPS, Math.max(0, Math.round((height - low) / step())));
    }

    /** Metres between two heights that can be told apart. */
    float step() {
        return (high - low) / STEPS;
    }

    float sizeX() {
        return cellsX * spacing;
    }

    float sizeZ() {
        return cellsZ * spacing;
    }

    boolean has(int x, int z) {
        return x >= 0 && z >= 0 && x <= cellsX && z <= cellsZ;
    }

    /** The height of a sample, its numbers brought inside; also under a hole. */
    float height(int x, int z) {
        int sx = Math.min(cellsX, Math.max(0, x));
        int sz = Math.min(cellsZ, Math.max(0, z));
        return low + (blocks[block(sx, sz)].heights[in(sx, sz)] & 0xffff) * step();
    }

    /** The height between samples, in metres from the terrain's corner. */
    float ground(float x, float z) {
        float fx = Math.min(cellsX, Math.max(0f, x / spacing));
        float fz = Math.min(cellsZ, Math.max(0f, z / spacing));
        int ix = Math.min(cellsX - 1, (int) fx);
        int iz = Math.min(cellsZ - 1, (int) fz);
        float tx = fx - ix;
        float tz = fz - iz;
        return (height(ix, iz) * (1f - tx) + height(ix + 1, iz) * tx) * (1f - tz)
                + (height(ix, iz + 1) * (1f - tx) + height(ix + 1, iz + 1) * tx) * tz;
    }

    /** Degrees, from the samples round a place in metres from the corner. */
    float slope(float x, float z) {
        float dx = (ground(x + spacing, z) - ground(x - spacing, z)) / (2f * spacing);
        float dz = (ground(x, z + spacing) - ground(x, z - spacing)) / (2f * spacing);
        return (float) Math.toDegrees(Math.atan(Math.sqrt(dx * dx + dz * dz)));
    }

    boolean hole(int x, int z) {
        return blocks[block(x, z)].holes[in(x, z)];
    }

    int weight(int x, int z, int layer) {
        return blocks[block(x, z)].weights[in(x, z) * TerrainData.LAYERS + layer] & 0xff;
    }

    TerrainState withSettings(JsonValue settings) {
        return new TerrainState(this, settings, blocks);
    }

    /** Whether both have the same size, spacing and range, so that blocks can be compared. */
    boolean isLike(TerrainState other) {
        return cellsX == other.cellsX && cellsZ == other.cellsZ && spacing == other.spacing && low == other.low
                && high == other.high;
    }

    /** Calls back with the blocks that are not the same as another state's of the same size. */
    void different(TerrainState other, Area each) {
        for (int i = 0; i < blocks.length; i++) {
            if (blocks[i] != other.blocks[i]) {
                int x = i % across * SIZE;
                int z = i / across * SIZE;
                each.at(x, z, Math.min(cellsX, x + SIZE - 1), Math.min(cellsZ, z + SIZE - 1));
            }
        }
    }

    boolean sameAs(TerrainState other) {
        if (!isLike(other)) {
            return false;
        }
        for (int i = 0; i < blocks.length; i++) {
            Block a = blocks[i];
            Block b = other.blocks[i];
            if (a != b && !(java.util.Arrays.equals(a.heights, b.heights)
                    && java.util.Arrays.equals(a.weights, b.weights) && java.util.Arrays.equals(a.holes, b.holes))) {
                return false;
            }
        }
        return settings == other.settings || PrefabDocument.same(settings, other.settings);
    }

    /** The memory of what this has and the other does not. */
    long bytesBeside(TerrainState other) {
        long out = 0;
        for (int i = 0; i < blocks.length; i++) {
            Block a = blocks[i];
            Block b = isLike(other) ? other.blocks[i] : null;
            out += b != null && a.heights == b.heights ? 0 : 2L * SIZE * SIZE;
            out += b != null && a.weights == b.weights ? 0 : 4L * SIZE * SIZE;
            out += b != null && a.holes == b.holes ? 0 : SIZE * SIZE;
        }
        return out;
    }

    /** All samples as a game reads them. */
    TerrainData data() {
        TerrainData out = new TerrainData(cellsX, cellsZ, spacing, low, high);
        write(out, 0, 0, cellsX, cellsZ);
        return out;
    }

    /** Writes samples into numbers of the same size. */
    void write(TerrainData out, int x0, int z0, int x1, int z1) {
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) {
                Block b = blocks[block(x, z)];
                int at = in(x, z);
                out.setHeight(x, z, low + (b.heights[at] & 0xffff) * step());
                out.setHole(x, z, b.holes[at]);
                int w = at * TerrainData.LAYERS;
                out.setWeights(x, z, b.weights[w] & 0xff, b.weights[w + 1] & 0xff, b.weights[w + 2] & 0xff,
                        b.weights[w + 3] & 0xff);
            }
        }
    }

    Painter paint() {
        return new Painter();
    }

    /** Makes another state; what it does not touch is shared. */
    final class Painter {
        private final Block[] now = blocks.clone();

        /** Sets a height, brought into the range. */
        Painter height(int x, int z, float height) {
            int i = block(x, z);
            Block b = now[i];
            short raw = (short) raw(height);
            if (b.heights[in(x, z)] != raw) {
                if (b.heights == blocks[i].heights) {
                    b = new Block(b.heights.clone(), b.weights, b.holes);
                    now[i] = b;
                }
                b.heights[in(x, z)] = raw;
            }
            return this;
        }

        Painter hole(int x, int z, boolean hole) {
            int i = block(x, z);
            Block b = now[i];
            if (b.holes[in(x, z)] != hole) {
                if (b.holes == blocks[i].holes) {
                    b = new Block(b.heights, b.weights, b.holes.clone());
                    now[i] = b;
                }
                b.holes[in(x, z)] = hole;
            }
            return this;
        }

        /** Sets how much of each layer shows; brought to 255 together, and the first layer if all are 0. */
        Painter weights(int x, int z, float[] w) {
            float sum = w[0] + w[1] + w[2] + w[3];
            int i = block(x, z);
            int at = in(x, z) * TerrainData.LAYERS;
            int[] out = new int[TerrainData.LAYERS];
            int rest = 255;
            int most = 0;
            for (int l = 0; l < out.length; l++) {
                out[l] = sum > 0f ? Math.round(w[l] / sum * 255f) : l == 0 ? 255 : 0;
                rest -= out[l];
                most = out[l] > out[most] ? l : most;
            }
            out[most] += rest;
            Block b = now[i];
            boolean same = true;
            for (int l = 0; l < out.length; l++) {
                same &= b.weights[at + l] == (byte) out[l];
            }
            if (!same) {
                if (b.weights == blocks[i].weights) {
                    b = new Block(b.heights, b.weights.clone(), b.holes);
                    now[i] = b;
                }
                for (int l = 0; l < out.length; l++) {
                    b.weights[at + l] = (byte) out[l];
                }
            }
            return this;
        }

        TerrainState done() {
            return new TerrainState(TerrainState.this, settings, now);
        }
    }
}
