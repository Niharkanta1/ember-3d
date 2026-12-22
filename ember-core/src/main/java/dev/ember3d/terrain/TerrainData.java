package dev.ember3d.terrain;

import dev.ember3d.core.PublicApi;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * The numbers of a landscape (F3-113), what a {@code .terrain} file holds: a height for each sample in steps of a 65
 * 535th of a range, how much each of four layers is seen there, and holes. A sample is a corner of the grid, so {@code
 * 64} cells have {@code 65} samples along a side. Heights are in metres over the terrain's own origin.
 *
 * <p>For tools and for making a landscape in code; a game asks its {@link Terrain}.
 */
@PublicApi
public final class TerrainData {

    /** Cells along a side of a chunk; a terrain's sides are multiples of it. */
    public static final int CHUNK = 64;
    /** The most cells along a side. */
    public static final int MAX_CELLS = 1024;
    public static final int LAYERS = 4;

    private static final int MAGIC = 0x454d5452;   // EMTR
    private static final int VERSION = 1;
    private static final int HEAD = 4 * 8;
    private static final int STEPS = 65_535;

    private final int cellsX;
    private final int cellsZ;
    private final int samplesX;
    private final float spacing;
    private final float low;
    private final float high;
    private final float step;
    private final short[] heights;
    private final byte[] weights;
    private final boolean[] holes;

    /**
     * Flat ground at height 0, or as near as the range has it, all of the first layer.
     *
     * @param cellsX cells along X, a multiple of {@link #CHUNK} up to {@link #MAX_CELLS}
     * @param cellsZ the same along Z
     * @param spacing metres between samples: 0.5, 1 or 2
     * @param low the lowest height there can be, in metres
     * @param high the highest
     * @throws IllegalArgumentException naming what does not fit
     */
    public TerrainData(int cellsX, int cellsZ, float spacing, float low, float high) {
        String problem = problem(cellsX, cellsZ, spacing, low, high);
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
        this.cellsX = cellsX;
        this.cellsZ = cellsZ;
        this.spacing = spacing;
        this.low = low;
        this.high = high;
        samplesX = cellsX + 1;
        step = (high - low) / STEPS;
        int count = samplesX * (cellsZ + 1);
        heights = new short[count];
        weights = new byte[count * LAYERS];
        holes = new boolean[count];
        Arrays.fill(heights, (short) raw(0f));
        for (int i = 0; i < count; i++) {
            weights[i * LAYERS] = (byte) 255;
        }
    }

    private static String problem(int cellsX, int cellsZ, float spacing, float low, float high) {
        for (int cells : new int[] {cellsX, cellsZ}) {
            if (cells < CHUNK || cells > MAX_CELLS || cells % CHUNK != 0) {
                return "a side of a terrain has 64 to 1024 cells, a multiple of 64 (was " + cells + ")";
            }
        }
        if (spacing != 0.5f && spacing != 1f && spacing != 2f) {
            return "a terrain's spacing is 0.5, 1 or 2 m (was " + spacing + ")";
        }
        if (!(high - low >= 1f) || !(high - low <= 4000f) || !Float.isFinite(low)) {
            return "a terrain's heights span 1 to 4000 m (were " + low + " to " + high + ")";
        }
        return null;
    }

    /** Cells along X. */
    public int cellsX() {
        return cellsX;
    }

    /** Cells along Z. */
    public int cellsZ() {
        return cellsZ;
    }

    /** Samples along X, one more than cells. */
    public int samplesX() {
        return samplesX;
    }

    /** Samples along Z. */
    public int samplesZ() {
        return cellsZ + 1;
    }

    /** Metres between samples. */
    public float spacing() {
        return spacing;
    }

    /** The lowest height there can be. */
    public float low() {
        return low;
    }

    /** The highest height there can be. */
    public float high() {
        return high;
    }

    /** Metres between two heights that can be told apart. */
    public float step() {
        return step;
    }

    private int raw(float height) {
        return Math.min(STEPS, Math.max(0, Math.round((height - low) / step)));
    }

    int at(int x, int z) {
        if (x < 0 || z < 0 || x >= samplesX || z > cellsZ) {
            throw new IndexOutOfBoundsException("The terrain has " + samplesX + " x " + samplesZ() + " samples (asked "
                    + "for " + x + ", " + z + ")");
        }
        return z * samplesX + x;
    }

    /** The height of a sample, also under a hole. */
    public float height(int x, int z) {
        return low + (heights[at(x, z)] & 0xffff) * step;
    }

    /** The height of a sample, its numbers brought inside. */
    float near(int x, int z) {
        int i = Math.min(cellsZ, Math.max(0, z)) * samplesX + Math.min(cellsX, Math.max(0, x));
        return low + (heights[i] & 0xffff) * step;
    }

    /** Sets a height, brought into the range. */
    public void setHeight(int x, int z, float height) {
        heights[at(x, z)] = (short) raw(height);
    }

    /** Whether a sample is missing: every triangle that touches it is neither drawn nor solid. */
    public boolean hole(int x, int z) {
        return holes[at(x, z)];
    }

    /** Takes a sample out, or puts it back at the height it had. */
    public void setHole(int x, int z, boolean hole) {
        holes[at(x, z)] = hole;
    }

    /** How much of a layer a sample shows, 0 to 255; the four add up to 255. */
    public int weight(int x, int z, int layer) {
        return weights[at(x, z) * LAYERS + layer] & 0xff;
    }

    /**
     * Sets the four weights of a sample; they are scaled so that they add up to 255.
     *
     * @throws IllegalArgumentException if one is below 0 or all are 0
     */
    public void setWeights(int x, int z, float a, float b, float c, float d) {
        float sum = a + b + c + d;
        if (!(a >= 0f) || !(b >= 0f) || !(c >= 0f) || !(d >= 0f) || !(sum > 0f) || Float.isInfinite(sum)) {
            throw new IllegalArgumentException("Weights are 0 or more, and not all 0 (were " + a + ", " + b + ", " + c
                    + ", " + d + ")");
        }
        int i = at(x, z) * LAYERS;
        int wa = Math.round(a / sum * 255f);
        int wb = Math.round(b / sum * 255f);
        int wc = Math.round(c / sum * 255f);
        int wd = Math.round(d / sum * 255f);
        int rest = 255 - wa - wb - wc - wd;   // a few at most; the strongest takes them
        if (wa >= wb && wa >= wc && wa >= wd) {
            wa += rest;
        } else if (wb >= wc && wb >= wd) {
            wb += rest;
        } else if (wc >= wd) {
            wc += rest;
        } else {
            wd += rest;
        }
        weights[i] = (byte) wa;
        weights[i + 1] = (byte) wb;
        weights[i + 2] = (byte) wc;
        weights[i + 3] = (byte) wd;
    }

    /** A copy that shares nothing. */
    public TerrainData copy() {
        TerrainData out = new TerrainData(cellsX, cellsZ, spacing, low, high);
        System.arraycopy(heights, 0, out.heights, 0, heights.length);
        System.arraycopy(weights, 0, out.weights, 0, weights.length);
        System.arraycopy(holes, 0, out.holes, 0, holes.length);
        return out;
    }

    /** What a {@code .terrain} file holds: packed, the same bytes for the same numbers. */
    public byte[] write() {
        int count = heights.length;
        byte[] plain = new byte[count * (2 + LAYERS) + (count + 7) / 8];
        int before = 0;
        for (int i = 0; i < count; i++) {   // what differs from the sample before packs well; high bytes first
            int raw = heights[i] & 0xffff;
            int left = i % samplesX == 0 && i > 0 ? heights[i - samplesX] & 0xffff : before;
            int d = raw - left;
            plain[i] = (byte) (d >> 8);
            plain[count + i] = (byte) d;
            before = raw;
            for (int l = 0; l < LAYERS; l++) {
                plain[(2 + l) * count + i] = weights[i * LAYERS + l];
            }
            if (holes[i]) {
                plain[(2 + LAYERS) * count + (i >> 3)] |= (byte) (1 << (i & 7));
            }
        }
        Deflater deflater = new Deflater(6);
        ByteArrayOutputStream packed = new ByteArrayOutputStream(count);
        try {
            deflater.setInput(plain);
            deflater.finish();
            byte[] part = new byte[1 << 16];
            while (!deflater.finished()) {
                packed.write(part, 0, deflater.deflate(part));
            }
        } finally {
            deflater.end();
        }
        ByteBuffer out = ByteBuffer.allocate(HEAD + packed.size());
        out.putInt(MAGIC).putInt(VERSION).putInt(cellsX).putInt(cellsZ).putFloat(spacing).putFloat(low).putFloat(high)
                .putInt(hash(plain)).put(packed.toByteArray());
        return out.array();
    }

    private static int hash(byte[] plain) {
        int h = 0x811c9dc5;
        for (byte b : plain) {
            h = (h ^ b) * 0x01000193;
        }
        return h;
    }

    /**
     * Reads what {@link #write} made.
     *
     * @throws IllegalArgumentException saying what is wrong with the bytes
     */
    public static TerrainData read(byte[] file) {
        ByteBuffer in = ByteBuffer.wrap(file);
        if (file.length < HEAD || in.getInt() != MAGIC) {
            throw new IllegalArgumentException("this is no .terrain file");
        }
        int version = in.getInt();
        if (version != VERSION) {
            throw new IllegalArgumentException("the file is of version " + version + ", and this engine reads version "
                    + VERSION + (version > VERSION ? "; it needs a newer engine" : "; save it again in the editor"));
        }
        int cellsX = in.getInt();
        int cellsZ = in.getInt();
        float spacing = in.getFloat();
        float low = in.getFloat();
        float high = in.getFloat();
        String problem = problem(cellsX, cellsZ, spacing, low, high);
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
        int hash = in.getInt();
        TerrainData out = new TerrainData(cellsX, cellsZ, spacing, low, high);
        int count = out.heights.length;
        byte[] plain = new byte[count * (2 + LAYERS) + (count + 7) / 8];
        Inflater inflater = new Inflater();
        int got = 0;
        try {
            inflater.setInput(file, HEAD, file.length - HEAD);
            while (got < plain.length) {
                int n = inflater.inflate(plain, got, plain.length - got);
                if (n == 0) {
                    break;
                }
                got += n;
            }
        } catch (DataFormatException e) {
            got = -1;
        } finally {
            inflater.end();
        }
        if (got != plain.length || hash(plain) != hash) {
            throw new IllegalArgumentException("the file is damaged or cut short; take it from a backup");
        }
        int before = 0;
        for (int i = 0; i < count; i++) {
            int left = i % out.samplesX == 0 && i > 0 ? out.heights[i - out.samplesX] & 0xffff : before;
            before = left + (short) (plain[i] << 8 | plain[count + i] & 0xff) & 0xffff;
            out.heights[i] = (short) before;
            for (int l = 0; l < LAYERS; l++) {
                out.weights[i * LAYERS + l] = plain[(2 + l) * count + i];
            }
            out.holes[i] = (plain[(2 + LAYERS) * count + (i >> 3)] >> (i & 7) & 1) != 0;
        }
        return out;
    }
}
