package dev.ember3d.terrain;

import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * What a {@code .plants} file holds (F3-116): how thick each kind of grass stands, a value for each square metre, and
 * every tree. Kinds go by their names in the terrain's settings. For tools; games ask {@link TerrainPlants}.
 */
@PublicApi
public final class TerrainPlantData {

    private static final int MAGIC = 0x45504C54;   // "EPLT"
    private static final int VERSION = 1;
    private static final int MOST_ACROSS = 4096;
    private static final int MOST_TREES = 200_000;

    private final int width;
    private final int depth;
    private final List<String> grassKinds = new ArrayList<>();
    private final List<byte[]> grass = new ArrayList<>();
    private final List<String> treeKinds = new ArrayList<>();
    private final IntArray kinds = new IntArray();
    private final FloatArray trees = new FloatArray();   // x, z, turn, size

    /** Nothing yet. @param width metres along X, whole ones; as {@code depth} along Z */
    public TerrainPlantData(int width, int depth) {
        if (width < 1 || depth < 1 || width > MOST_ACROSS || depth > MOST_ACROSS) {
            throw new IllegalArgumentException("Plants need 1 to " + MOST_ACROSS + " m a side (was " + width + " x "
                    + depth + ")");
        }
        this.width = width;
        this.depth = depth;
    }

    public int width() {
        return width;
    }

    public int depth() {
        return depth;
    }

    /** The kinds of grass there are values for. */
    public List<String> grassKinds() {
        return List.copyOf(grassKinds);
    }

    /**
     * How thick a kind stands in each square metre, 0 to 255 without a sign, row by row along X from the corner; not a
     * copy. Null for a kind there is none of.
     */
    public byte[] grass(String kind) {
        int at = grassKinds.indexOf(kind);
        return at < 0 ? null : grass.get(at);
    }

    /** The same, with a new kind's values all 0. */
    public byte[] makeGrass(String kind) {
        byte[] its = grass(kind);
        if (its == null) {
            its = new byte[width * depth];
            grassKinds.add(Objects.requireNonNull(kind, "kind"));
            grass.add(its);
        }
        return its;
    }

    /** Adds a tree. @param x metres from the terrain's middle, as {@code z} */
    public void addTree(String kind, float x, float z, float turnDegrees, float size) {
        int at = treeKinds.indexOf(kind);
        if (at < 0) {
            at = treeKinds.size();
            treeKinds.add(Objects.requireNonNull(kind, "kind"));
        }
        kinds.add(at);
        trees.addAll(x, z, turnDegrees, size);
    }

    /** How many trees there are. */
    public int trees() {
        return kinds.size;
    }

    public String treeKind(int tree) {
        return treeKinds.get(kinds.get(tree));
    }

    /** Metres from the terrain's middle along X. */
    public float treeX(int tree) {
        return trees.get(tree * 4);
    }

    public float treeZ(int tree) {
        return trees.get(tree * 4 + 1);
    }

    /** Degrees. */
    public float treeTurn(int tree) {
        return trees.get(tree * 4 + 2);
    }

    public float treeSize(int tree) {
        return trees.get(tree * 4 + 3);
    }

    /** The file: places to the centimetre, sizes to a thousandth. */
    public byte[] write() {
        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(plain)) {
            out.writeInt(width);
            out.writeInt(depth);
            out.writeInt(grass.size());
            for (int i = 0; i < grass.size(); i++) {
                out.writeUTF(grassKinds.get(i));
                out.write(grass.get(i));
            }
            out.writeInt(treeKinds.size());
            for (String kind : treeKinds) {
                out.writeUTF(kind);
            }
            out.writeInt(kinds.size);
            for (int i = 0; i < kinds.size; i++) {
                out.writeShort(kinds.get(i));
                out.writeInt(Math.round(treeX(i) * 100f));
                out.writeInt(Math.round(treeZ(i) * 100f));
                out.writeShort(Math.round(treeTurn(i) / 360f * 65_536f));
                out.writeShort(Math.round(Math.max(0f, Math.min(65f, treeSize(i))) * 1000f));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        byte[] bytes = plain.toByteArray();
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(file)) {
            out.writeInt(MAGIC);
            out.writeInt(VERSION);
            out.writeInt(TerrainData.hash(bytes));
            out.writeInt(bytes.length);
            try (DeflaterOutputStream packed = new DeflaterOutputStream(out)) {
                packed.write(bytes);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return file.toByteArray();
    }

    /**
     * Reads what {@link #write} made.
     *
     * @throws IllegalArgumentException saying what is wrong with the bytes
     */
    public static TerrainPlantData read(byte[] file) {
        try (DataInputStream head = new DataInputStream(new ByteArrayInputStream(file))) {
            if (file.length < 16 || head.readInt() != MAGIC) {
                throw new IllegalArgumentException("this is no .plants file");
            }
            int version = head.readInt();
            if (version != VERSION) {
                throw new IllegalArgumentException("the file is of version " + version + ", and this engine reads "
                        + "version " + VERSION);
            }
            int hash = head.readInt();
            int length = head.readInt();
            if (length < 0 || length > (1 << 28)) {
                throw new IOException("length");
            }
            byte[] plain = new byte[length];
            new DataInputStream(new InflaterInputStream(head)).readFully(plain);
            if (TerrainData.hash(plain) != hash) {
                throw new IOException("hash");
            }
            return parse(new DataInputStream(new ByteArrayInputStream(plain)));
        } catch (IOException e) {
            throw new IllegalArgumentException("the file is damaged or cut short; take it from a backup", e);
        }
    }

    private static TerrainPlantData parse(DataInputStream in) throws IOException {
        TerrainPlantData out = new TerrainPlantData(in.readInt(), in.readInt());
        for (int i = in.readInt(); i > 0; i--) {
            in.readFully(out.makeGrass(in.readUTF()));
        }
        String[] names = new String[in.readInt()];
        for (int i = 0; i < names.length; i++) {
            names[i] = in.readUTF();
        }
        int count = in.readInt();
        if (count < 0 || count > MOST_TREES) {
            throw new IOException("trees");
        }
        for (int i = 0; i < count; i++) {
            int kind = in.readUnsignedShort();
            if (kind >= names.length) {
                throw new IOException("kind");
            }
            out.addTree(names[kind], in.readInt() / 100f, in.readInt() / 100f, in.readUnsignedShort() * 360f / 65_536f,
                    in.readUnsignedShort() / 1000f);
        }
        return out;
    }
}
