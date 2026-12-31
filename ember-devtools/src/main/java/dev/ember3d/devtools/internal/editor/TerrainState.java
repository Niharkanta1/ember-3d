package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.terrain.TerrainData;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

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
    /** The same without its paths; null if it has none (F3-115). */
    private final TerrainState under;
    /** Its grass and trees (F3-116). */
    final PlantState plants;

    private TerrainState(TerrainState like, JsonValue settings, Block[] blocks, TerrainState under) {
        this(like, settings, blocks, under, like.plants);
    }

    private TerrainState(TerrainState like, JsonValue settings, Block[] blocks, TerrainState under,
            PlantState plants) {
        this.under = under;
        this.plants = plants;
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
        plants = PlantState.empty(cellsX * spacing, cellsZ * spacing);
        under = null;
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
        float x0 = Math.max(0f, x - spacing);   // at the edge from one side only
        float z0 = Math.max(0f, z - spacing);
        float x1 = Math.min(sizeX(), x + spacing);
        float z1 = Math.min(sizeZ(), z + spacing);
        float dx = (ground(x1, z) - ground(x0, z)) / Math.max(0.01f, x1 - x0);
        float dz = (ground(x, z1) - ground(x, z0)) / Math.max(0.01f, z1 - z0);
        return (float) Math.toDegrees(Math.atan(Math.sqrt(dx * dx + dz * dz)));
    }

    boolean hole(int x, int z) {
        return blocks[block(x, z)].holes[in(x, z)];
    }

    int weight(int x, int z, int layer) {
        return blocks[block(x, z)].weights[in(x, z) * TerrainData.LAYERS + layer] & 0xff;
    }

    TerrainState withSettings(JsonValue settings) {
        return new TerrainState(this, settings, blocks, under == null ? null : under.withSettings(settings));
    }

    TerrainState withPlants(PlantState plants) {
        return plants == this.plants ? this : new TerrainState(this, settings, blocks,
                under == null ? null : under.withPlants(plants), plants);
    }

    /** The ground without its paths, which is what brushes work on. */
    TerrainState under() {
        return under == null ? this : under;
    }

    /** This, with paths, over the ground without them. */
    TerrainState over(TerrainState ground) {
        return new TerrainState(this, ground.settings, blocks, ground, ground.plants);
    }

    /** The same with the blocks of another state wherever they say the same, so that nothing seems to be different. */
    TerrainState sharing(TerrainState other) {
        if (!isLike(other)) {
            return this;
        }
        Block[] out = blocks.clone();
        for (int i = 0; i < out.length; i++) {
            if (out[i] != other.blocks[i] && same(out[i], other.blocks[i])) {
                out[i] = other.blocks[i];
            }
        }
        return new TerrainState(this, settings, out, under == null ? null : under.sharing(other.under()));
    }

    private static boolean same(Block a, Block b) {
        return Arrays.equals(a.heights, b.heights) && Arrays.equals(a.weights, b.weights)
                && Arrays.equals(a.holes, b.holes);
    }

    /**
     * Layers in another order.
     *
     * @param from for each number the one it had, or -1 for a new one; the first takes the place of those that go
     */
    TerrainState layers(int[] from) {
        Painter out = paint();
        float[] w = new float[TerrainData.LAYERS];
        for (int z = 0; z <= cellsZ; z++) {
            for (int x = 0; x <= cellsX; x++) {
                float sum = 0f;
                for (int l = 0; l < w.length; l++) {
                    w[l] = l < from.length && from[l] >= 0 ? weight(x, z, from[l]) : 0f;
                    sum += w[l];
                }
                w[0] += 255f - sum;
                out.weights(x, z, w);
            }
        }
        return out.done();
    }

    /** What the ground under the paths has where it is different, in few bytes; null without paths. */
    byte[] underPaths() {
        if (under == null) {
            return null;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (DataOutputStream data = new DataOutputStream(new DeflaterOutputStream(out))) {
            int last = 0;
            for (int i = 0; i < blocks.length; i++) {
                if (blocks[i] == under.blocks[i]) {
                    continue;
                }
                for (int k = 0; k < SIZE * SIZE; k++) {
                    Block a = blocks[i];
                    Block b = under.blocks[i];
                    int w = k * TerrainData.LAYERS;
                    if (a.heights[k] != b.heights[k] || !Arrays.equals(a.weights, w, w + TerrainData.LAYERS,
                            b.weights, w, w + TerrainData.LAYERS)) {
                        data.writeInt(i * SIZE * SIZE + k - last);
                        last = i * SIZE * SIZE + k;
                        data.writeShort(b.heights[k]);
                        data.write(b.weights, w, TerrainData.LAYERS);
                    }
                }
            }
            data.writeInt(-1);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    /** This, which has paths, with the ground under them that {@link #underPaths} wrote. */
    TerrainState withUnder(byte[] written) {
        Block[] ground = blocks.clone();
        try (DataInputStream data = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(written)))) {
            int at = 0;
            for (int by = data.readInt(); by >= 0; by = data.readInt()) {
                at += by;
                int i = at / (SIZE * SIZE);
                int k = at % (SIZE * SIZE);
                if (ground[i] == blocks[i]) {
                    ground[i] = new Block(blocks[i].heights.clone(), blocks[i].weights.clone(), blocks[i].holes);
                }
                ground[i].heights[k] = data.readShort();
                data.readFully(ground[i].weights, k * TerrainData.LAYERS, TerrainData.LAYERS);
            }
        } catch (IOException | ArrayIndexOutOfBoundsException e) {
            throw new IllegalArgumentException("the ground under its paths cannot be read: " + e.getMessage(), e);
        }
        return over(new TerrainState(this, settings, ground, null));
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
        if (!isLike(other) || !plants.sameAs(other.plants)) {
            return false;
        }
        for (int i = 0; i < blocks.length; i++) {
            if (blocks[i] != other.blocks[i] && !same(blocks[i], other.blocks[i])) {
                return false;
            }
        }
        if ((under != null || other.under != null) && !under().sameAs(other.under())) {
            return false;
        }
        return settings == other.settings || PrefabDocument.same(settings, other.settings);
    }

    /** The memory of what this has and the other does not. */
    long bytesBeside(TerrainState other) {
        long out = plants.bytesBeside(other.plants);
        for (int i = 0; i < blocks.length; i++) {
            Block a = blocks[i];
            Block b = isLike(other) ? other.blocks[i] : null;
            out += b != null && a.heights == b.heights ? 0 : 2L * SIZE * SIZE;
            out += b != null && a.weights == b.weights ? 0 : 4L * SIZE * SIZE;
            out += b != null && a.holes == b.holes ? 0 : SIZE * SIZE;
            out += under == null || under.blocks[i] == a || b != null && under.blocks[i] == other.under().blocks[i] ? 0
                    : 7L * SIZE * SIZE;
        }
        return out;
    }

    /**
     * A part of it as a ground of its own, without what is said of paths under it (F3-184).
     *
     * @param x0 its first sample; it has {@code cells} + 1 along each side
     */
    TerrainState part(int x0, int z0, int cells, JsonValue settings) {
        TerrainData out = new TerrainData(cells, cells, spacing, low, high);
        for (int z = 0; z <= cells; z++) {
            for (int x = 0; x <= cells; x++) {
                copy(x0 + x, z0 + z, out, x, z, x < cells && z < cells);
            }
        }
        return new TerrainState(out, settings).withPlants(plants.part(Math.round(x0 * spacing),
                Math.round(z0 * spacing), Math.round(cells * spacing), Math.round(cells * spacing)));
    }

    /** Writes one sample to another place of other numbers. */
    void copy(int x, int z, TerrainData out, int toX, int toZ, boolean withHole) {
        out.setHeight(toX, toZ, height(x, z));
        out.setWeights(toX, toZ, weight(x, z, 0), weight(x, z, 1), weight(x, z, 2), weight(x, z, 3));
        if (withHole) {
            out.setHole(toX, toZ, hole(x, z));
        }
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
            return new TerrainState(TerrainState.this, settings, now, null);
        }
    }
}
