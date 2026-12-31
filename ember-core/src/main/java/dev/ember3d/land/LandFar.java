package dev.ember3d.land;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.terrain.Terrain;
import dev.ember3d.terrain.TerrainData;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * What is known of a land where no piece is loaded (F3-183): a height and a colour every few metres, and for each piece
 * the heights just inside its edges, which its neighbours need for the light on theirs. Tools make it from the pieces
 * with {@link #bake} and keep it in a {@code .far} file; games only name the file in the land.
 */
@PublicApi
public final class LandFar {

    private static final int MAGIC = 0x4c414e44;
    private static final int VERSION = 1;
    private static final int HEAD = 40;
    private static final int LARGEST = 1 << 26;
    /** The sides of a piece: smallest x, largest x, smallest z, largest z. */
    private static final int SIDES = 4;

    private final int across;
    private final int down;
    private final int cells;
    private final float spacing;
    private final int step;
    private final float low;
    private final float high;
    private final int width;
    private final int depth;
    private final short[] heights;
    private final byte[] colours;
    private final boolean[] there;
    private final short[] rims;

    /** What the ground looks like from afar, for {@link #bake}. */
    public interface Colours {
        /** The colour of a layer of a piece's terrain, in linear light. */
        void ground(Terrain terrain, int layer, Color out);

        /** The colour of its water. */
        void water(Terrain terrain, Color out);
    }

    private LandFar(int across, int down, int cells, float spacing, int step, float low, float high) {
        this.across = across;
        this.down = down;
        this.cells = cells;
        this.spacing = spacing;
        this.step = step;
        this.low = low;
        this.high = high;
        width = across * (cells / step) + 1;
        depth = down * (cells / step) + 1;
        heights = new short[width * depth];
        colours = new byte[width * depth * 3];
        there = new boolean[across * down];
        rims = new short[across * down * SIDES * (cells + 1)];
    }

    /**
     * Makes the far view of a land.
     *
     * @param pieces the terrain of each place, row by row along X, not placed in a world; null where there is none. All
     *     need the same size, spacing and range of heights
     * @param metres from one height to the next, 16 is a good one; a piece must be a multiple of it
     * @throws IllegalArgumentException if they do not fit together, naming the first that does not
     */
    public static LandFar bake(int across, int down, Terrain[] pieces, float metres, Colours look) {
        if (pieces.length != across * down) {
            throw new IllegalArgumentException("A land of " + across + " x " + down + " needs as many pieces (were "
                    + pieces.length + ")");
        }
        Terrain first = null;
        for (Terrain piece : pieces) {
            if (piece == null) {
                continue;
            }
            first = first == null ? piece : first;
            String wrong = differs(first.data(), piece.data());
            if (wrong != null) {
                throw new IllegalArgumentException("'" + piece.asset() + "' does not fit '" + first.asset() + "': "
                        + wrong);
            }
        }
        if (first == null) {
            throw new IllegalArgumentException("A land needs a piece with a terrain");
        }
        TerrainData like = first.data();
        int step = Math.round(metres / like.spacing());
        if (step < 1 || like.cellsX() % step != 0) {
            throw new IllegalArgumentException("A piece of " + first.sizeX() + " m cannot have a far view with a point "
                    + "every " + metres + " m");
        }
        LandFar out = new LandFar(across, down, like.cellsX(), like.spacing(), step, like.low(), like.high());
        for (int i = 0; i < pieces.length; i++) {
            if (pieces[i] != null) {
                out.there[i] = true;
                out.take(pieces[i], i % across, i / across, look);
            }
        }
        return out;
    }

    /** What keeps two pieces from being of one land, or null. */
    static String differs(TerrainData a, TerrainData b) {
        if (b.cellsX() != b.cellsZ()) {
            return "a piece must be square (was " + b.cellsX() + " x " + b.cellsZ() + " cells)";
        }
        if (a.cellsX() != b.cellsX() || a.spacing() != b.spacing()) {
            return "all pieces need the same size (" + a.cellsX() + " and " + b.cellsX() + " cells of " + a.spacing()
                    + " and " + b.spacing() + " m)";
        }
        return a.low() != b.low() || a.high() != b.high() ? "all pieces need the same range of heights (" + a.low()
                + " to " + a.high() + " and " + b.low() + " to " + b.high() + " m)" : null;
    }

    private void take(Terrain terrain, int px, int pz, Colours look) {
        TerrainData data = terrain.data();
        Vector3 origin = terrain.origin(new Vector3());
        int per = cells / step;
        Color sum = new Color();
        Color one = new Color();
        for (int j = 0; j <= per; j++) {
            for (int i = 0; i <= per; i++) {
                float x = origin.x + i * step * spacing;
                float z = origin.z + j * step * spacing;
                float water = terrain.waterAt(x, z);
                boolean wet = !Float.isNaN(water);
                float h = wet ? water - origin.y : data.height(i * step, j * step);
                int at = (pz * per + j) * width + px * per + i;
                heights[at] = pack(h);
                if (wet) {
                    look.water(terrain, sum);
                } else {
                    int count = 0;
                    sum.set(0f, 0f, 0f, 1f);
                    for (int k = 0; k < 25; k++) {   // the ground around, within this piece
                        float ox = clamp(x + (k % 5 - 2) * step * spacing / 5f, origin.x, origin.x + cells
                                * spacing);
                        float oz = clamp(z + (k / 5 - 2) * step * spacing / 5f, origin.z, origin.z + cells
                                * spacing);
                        int layer = terrain.layerAt(ox, oz);
                        if (layer >= 0) {
                            look.ground(terrain, layer, one);
                            sum.r += one.r;
                            sum.g += one.g;
                            sum.b += one.b;
                            count++;
                        }
                    }
                    float part = count == 0 ? 1f : 1f / count;
                    sum.set(sum.r * part, sum.g * part, sum.b * part, 1f);
                }
                colours[at * 3] = root(sum.r);
                colours[at * 3 + 1] = root(sum.g);
                colours[at * 3 + 2] = root(sum.b);
            }
        }
        for (int i = 0; i <= cells; i++) {
            rim(px, pz, 0, i, data.height(1, i));
            rim(px, pz, 1, i, data.height(cells - 1, i));
            rim(px, pz, 2, i, data.height(i, 1));
            rim(px, pz, 3, i, data.height(i, cells - 1));
        }
    }

    private static float clamp(float v, float low, float high) {
        return Math.max(low, Math.min(high, v));
    }

    private void rim(int px, int pz, int side, int i, float height) {
        rims[((pz * across + px) * SIDES + side) * (cells + 1) + i] = pack(height);
    }

    /** Dark colours keep their shades as square roots. */
    private static byte root(float linear) {
        return (byte) Math.round(Math.sqrt(clamp(linear, 0f, 1f)) * 255f);
    }

    private short pack(float height) {
        return (short) Math.round((clamp(height, low, high) - low) / (high - low) * 65_535f);
    }

    private float unpack(short raw) {
        return low + (raw & 0xffff) * (high - low) / 65_535f;
    }

    // ---- Asking ----

    int across() {
        return across;
    }

    int down() {
        return down;
    }

    /** Metres along a piece. */
    float pieceSize() {
        return cells * spacing;
    }

    /** Heights along a piece, less one. */
    int cellsOfPiece() {
        return cells / step;
    }

    /** Metres from one height to the next. */
    public float metres() {
        return step * spacing;
    }

    boolean has(int px, int pz) {
        return px >= 0 && pz >= 0 && px < across && pz < down && there[pz * across + px];
    }

    float height(int x, int z) {
        return unpack(heights[z * width + x]);
    }

    /** The same, for a place outside the nearest one inside. */
    float near(int x, int z) {
        return height(Math.max(0, Math.min(width - 1, x)), Math.max(0, Math.min(depth - 1, z)));
    }

    /** In linear light. */
    float colour(int x, int z, int channel) {
        float root = (colours[(z * width + x) * 3 + channel] & 0xff) / 255f;
        return root * root;
    }

    // ---- For tools ----

    /** Whether it is of a land with these pieces. */
    public boolean fits(Land land) {
        return across == land.across() && down == land.down() && pieceSize() == land.pieceSize();
    }

    /** Whether it knows a piece. */
    public boolean isThere(int pieceX, int pieceZ) {
        return has(pieceX, pieceZ);
    }

    /** The colour of a place, as it is seen on a screen; {@code u} and {@code v} go from 0 to 1 over the piece. */
    public Color colorAt(int pieceX, int pieceZ, float u, float v, Color out) {
        int per = cellsOfPiece();
        int x = pieceX * per + Math.round(clamp(u, 0f, 1f) * per);
        int z = pieceZ * per + Math.round(clamp(v, 0f, 1f) * per);
        return out.set((float) Math.pow(colour(x, z, 0), 1 / 2.2), (float) Math.pow(colour(x, z, 1), 1 / 2.2),
                (float) Math.pow(colour(x, z, 2), 1 / 2.2), 1f);
    }

    /** Whether a piece's heights, with those of its water, are still what it was made from. */
    public boolean isLike(int pieceX, int pieceZ, Terrain terrain) {
        TerrainData data = terrain.data();
        if (!has(pieceX, pieceZ) || data.cellsX() != cells || data.cellsZ() != cells || data.spacing() != spacing
                || data.low() != low || data.high() != high) {
            return false;
        }
        Vector3 origin = terrain.origin(new Vector3());
        int per = cellsOfPiece();
        for (int i = 0; i < (per + 1) * (per + 1); i++) {
            int x = i % (per + 1) * step;
            int z = i / (per + 1) * step;
            float water = terrain.waterAt(origin.x + x * spacing, origin.z + z * spacing);
            float height = Float.isNaN(water) ? data.height(x, z) : water - origin.y;
            // an edge has the numbers of the piece that was taken last; pieces that meet have the same
            if (Math.abs(pack(height) - heights[(pieceZ * per + z / step) * width + pieceX * per + x / step]) > 1) {
                return false;
            }
        }
        for (int i = 0; i <= cells; i++) {
            int at = (pieceZ * across + pieceX) * SIDES * (cells + 1) + i;
            if (rims[at] != pack(data.height(1, i)) || rims[at + cells + 1] != pack(data.height(cells - 1, i))
                    || rims[at + 2 * (cells + 1)] != pack(data.height(i, 1))
                    || rims[at + 3 * (cells + 1)] != pack(data.height(i, cells - 1))) {
                return false;
            }
        }
        return true;
    }

    /** The height one sample outside a piece, for {@link Terrain.Beyond}; NaN if nothing is there. */
    float beyond(int px, int pz, int x, int z) {
        int side = x < 0 ? 1 : x > cells ? 0 : z < 0 ? 3 : 2;
        int nx = px + (x < 0 ? -1 : x > cells ? 1 : 0);
        int nz = pz + (side < 2 ? 0 : z < 0 ? -1 : 1);
        int i = side < 2 ? z : x;
        if (!has(nx, nz) || i < 0 || i > cells) {
            return Float.NaN;
        }
        return unpack(rims[((nz * across + nx) * SIDES + side) * (cells + 1) + i]);
    }

    /** Whether a piece's terrain is of the size this was made for. */
    boolean fits(TerrainData data) {
        return data.cellsX() == cells && data.cellsZ() == cells && data.spacing() == spacing;
    }

    // ---- The file ----

    /** What a {@code .far} file holds. */
    public byte[] write() {
        ByteBuffer plain = ByteBuffer.allocate(plainSize());
        for (short h : heights) {
            plain.putShort(h);
        }
        plain.put(colours);
        for (boolean t : there) {
            plain.put((byte) (t ? 1 : 0));
        }
        int before = 0;
        for (short r : rims) {   // the difference to the one before packs better
            plain.putShort((short) (r - before));
            before = r;
        }
        Deflater deflater = new Deflater(9);
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        try {
            deflater.setInput(plain.array());
            deflater.finish();
            byte[] part = new byte[1 << 16];
            while (!deflater.finished()) {
                packed.write(part, 0, deflater.deflate(part));
            }
        } finally {
            deflater.end();
        }
        return ByteBuffer.allocate(HEAD + packed.size()).putInt(MAGIC).putInt(VERSION).putInt(across).putInt(down)
                .putInt(cells).putFloat(spacing).putInt(step).putFloat(low).putFloat(high).putInt(plain.capacity())
                .put(packed.toByteArray()).array();
    }

    private int plainSize() {
        return heights.length * 2 + colours.length + there.length + rims.length * 2;
    }

    /** @throws IllegalArgumentException if it is no such file, saying why */
    public static LandFar read(byte[] file) {
        ByteBuffer in = ByteBuffer.wrap(file);
        if (file.length < HEAD || in.getInt() != MAGIC) {
            throw new IllegalArgumentException("no far view of a land");
        }
        int version = in.getInt();
        if (version != VERSION) {
            throw new IllegalArgumentException("a far view of version " + version + ", but this engine reads " + VERSION
                    + "; make it again");
        }
        int across = in.getInt();
        int down = in.getInt();
        int cells = in.getInt();
        float spacing = in.getFloat();
        int step = in.getInt();
        float low = in.getFloat();
        float high = in.getFloat();
        int size = in.getInt();
        if (across < 1 || down < 1 || across > Land.MOST || down > Land.MOST || cells < 1 || cells
                > TerrainData.MAX_CELLS || step < 1 || cells % step != 0 || !(spacing > 0f) || !(high > low)
                || size < 1 || size > LARGEST) {
            throw new IllegalArgumentException("a damaged far view");
        }
        LandFar out = new LandFar(across, down, cells, spacing, step, low, high);
        if (size != out.plainSize()) {
            throw new IllegalArgumentException("a damaged far view");
        }
        byte[] bytes = new byte[size];
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(file, HEAD, file.length - HEAD);
            int at = 0;
            while (at < size) {
                int n = inflater.inflate(bytes, at, size - at);
                if (n <= 0) {
                    throw new IllegalArgumentException("a damaged far view: it ends too early");
                }
                at += n;
            }
        } catch (DataFormatException e) {
            throw new IllegalArgumentException("a damaged far view", e);
        } finally {
            inflater.end();
        }
        ByteBuffer plain = ByteBuffer.wrap(bytes);
        for (int i = 0; i < out.heights.length; i++) {
            out.heights[i] = plain.getShort();
        }
        plain.get(out.colours);
        for (int i = 0; i < out.there.length; i++) {
            out.there[i] = plain.get() != 0;
        }
        short before = 0;
        for (int i = 0; i < out.rims.length; i++) {
            before += plain.getShort();
            out.rims[i] = before;
        }
        return out;
    }
}
