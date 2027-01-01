package dev.ember3d.devtools.internal.editor;

import dev.ember3d.terrain.TerrainPlantData;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The grass and trees of an open terrain at one moment (F3-116), in blocks of 32 m that states share where nothing is
 * different. Never changed. Grass goes by whole metres from the corner, trees by metres from the middle.
 */
final class PlantState {

    static final int SIZE = 32;
    private static final Tree[] NONE = {};

    /** @param turn degrees */
    record Tree(String kind, float x, float z, float turn, float size) {
    }

    final int width;
    final int depth;
    private final int across;
    private final Map<String, byte[][]> grass;   // null blocks have none
    private final Tree[][] trees;

    PlantState(int width, int depth) {
        this(width, depth, Map.of(), new Tree[((width - 1) / SIZE + 1) * ((depth - 1) / SIZE + 1)][]);
        Arrays.fill(trees, NONE);
    }

    private PlantState(int width, int depth, Map<String, byte[][]> grass, Tree[][] trees) {
        this.width = width;
        this.depth = depth;
        this.grass = grass;
        this.trees = trees;
        across = (width - 1) / SIZE + 1;
    }

    /** For a terrain of this size. */
    static PlantState empty(float sizeX, float sizeZ) {
        return new PlantState((int) Math.ceil(sizeX), (int) Math.ceil(sizeZ));
    }

    static PlantState of(TerrainPlantData data) {
        PlantState out = new PlantState(data.width(), data.depth());
        for (String kind : data.grassKinds()) {
            byte[] its = data.grass(kind);
            float[] values = new float[its.length];
            for (int i = 0; i < its.length; i++) {
                values[i] = its[i] & 0xff;
            }
            out = out.withGrass(kind, values, 0, 0, out.width - 1, out.depth - 1);
        }
        List<Tree> all = new ArrayList<>();
        for (int i = 0; i < data.trees(); i++) {
            all.add(new Tree(data.treeKind(i), data.treeX(i), data.treeZ(i), data.treeTurn(i), data.treeSize(i)));
        }
        return all.isEmpty() ? out : out.withTrees(all, tree -> false);
    }

    TerrainPlantData data() {
        TerrainPlantData out = new TerrainPlantData(width, depth);
        grass.forEach((kind, blocks) -> {
            byte[] its = out.makeGrass(kind);
            for (int i = 0; i < blocks.length; i++) {
                if (blocks[i] != null) {
                    int x0 = i % across * SIZE;
                    int z0 = i / across * SIZE;
                    for (int z = z0; z < Math.min(depth, z0 + SIZE); z++) {
                        System.arraycopy(blocks[i], (z - z0) * SIZE, its, z * width + x0, Math.min(SIZE, width - x0));
                    }
                }
            }
        });
        for (Tree[] block : trees) {
            for (Tree t : block) {
                out.addTree(t.kind, t.x, t.z, t.turn, t.size);
            }
        }
        return out;
    }

    boolean isEmpty() {
        return grass.isEmpty() && trees() == 0;
    }

    int trees() {
        int out = 0;
        for (Tree[] block : trees) {
            out += block.length;
        }
        return out;
    }

    int trees(String kind) {
        int[] out = new int[1];
        each(tree -> out[0] += tree.kind.equals(kind) ? 1 : 0);
        return out[0];
    }

    void each(Consumer<Tree> tree) {
        for (Tree[] block : trees) {
            for (Tree t : block) {
                tree.accept(t);
            }
        }
    }

    /** Every tree whose middle is this near to a place from the middle. */
    void near(float x, float z, float radius, Consumer<Tree> tree) {
        int x0 = Math.max(0, (int) Math.floor((x + width / 2f - radius) / SIZE));
        int z0 = Math.max(0, (int) Math.floor((z + depth / 2f - radius) / SIZE));
        int x1 = Math.min(across - 1, (int) Math.floor((x + width / 2f + radius) / SIZE));
        int z1 = Math.min(trees.length / across - 1, (int) Math.floor((z + depth / 2f + radius) / SIZE));
        for (int bz = z0; bz <= z1; bz++) {
            for (int bx = x0; bx <= x1; bx++) {
                for (Tree t : trees[bz * across + bx]) {
                    if ((t.x - x) * (t.x - x) + (t.z - z) * (t.z - z) <= radius * radius) {
                        tree.accept(t);
                    }
                }
            }
        }
    }

    /** 0 to 255. */
    int grass(String kind, int x, int z) {
        byte[][] blocks = grass.get(kind);
        byte[] its = blocks == null ? null : blocks[z / SIZE * across + x / SIZE];
        return its == null ? 0 : its[z % SIZE * SIZE + x % SIZE] & 0xff;
    }

    /** The values of a kind, to work on. */
    float[] grass(String kind) {
        float[] out = new float[width * depth];
        if (grass.containsKey(kind)) {
            for (int i = 0; i < out.length; i++) {
                out[i] = grass(kind, i % width, i / width);
            }
        }
        return out;
    }

    /** With these values in a rectangle, both ends with it. @param values all of the terrain's */
    PlantState withGrass(String kind, float[] values, int x0, int z0, int x1, int z1) {
        byte[][] was = grass.get(kind);
        byte[][] now = was == null ? new byte[trees.length][] : was.clone();
        boolean any = false;
        for (int z = Math.max(0, z0); z <= Math.min(depth - 1, z1); z++) {
            for (int x = Math.max(0, x0); x <= Math.min(width - 1, x1); x++) {
                int block = z / SIZE * across + x / SIZE;
                int in = z % SIZE * SIZE + x % SIZE;
                byte value = (byte) Math.round(Math.max(0f, Math.min(255f, values[z * width + x])));
                if ((now[block] == null ? 0 : now[block][in]) != value) {
                    if (now[block] == null) {
                        now[block] = new byte[SIZE * SIZE];
                    } else if (was != null && now[block] == was[block]) {
                        now[block] = now[block].clone();
                    }
                    now[block][in] = value;
                    any = true;
                }
            }
        }
        if (!any) {
            return this;
        }
        Map<String, byte[][]> out = new LinkedHashMap<>(grass);
        out.put(kind, now);
        return new PlantState(width, depth, out, trees);
    }

    /** Without some trees, and with others. Those that are not on the terrain are left out. */
    PlantState withTrees(Collection<Tree> added, Predicate<Tree> removed) {
        Tree[][] out = trees.clone();
        boolean any = false;
        for (int i = 0; i < out.length; i++) {
            List<Tree> left = new ArrayList<>(out[i].length);
            for (Tree t : out[i]) {
                if (!removed.test(t)) {
                    left.add(t);
                }
            }
            if (left.size() < out[i].length) {
                out[i] = left.toArray(NONE);
                any = true;
            }
        }
        Map<Integer, List<Tree>> more = new LinkedHashMap<>();
        for (Tree t : added) {
            float fx = t.x + width / 2f;
            float fz = t.z + depth / 2f;
            if (fx >= 0f && fz >= 0f && fx < width && fz < depth) {
                more.computeIfAbsent((int) fz / SIZE * across + (int) fx / SIZE, k -> new ArrayList<>()).add(t);
            }
        }
        more.forEach((block, its) -> {
            its.addAll(0, List.of(out[block]));
            out[block] = its.toArray(NONE);
        });
        return any || !more.isEmpty() ? new PlantState(width, depth, grass, out) : this;
    }

    /** With another name for a kind of grass or trees; null takes all of it away. */
    PlantState renamed(boolean isGrass, String from, String to) {
        if (isGrass) {
            Map<String, byte[][]> out = new LinkedHashMap<>();
            grass.forEach((kind, blocks) -> {
                if (!kind.equals(from)) {
                    out.put(kind, blocks);
                } else if (to != null) {
                    out.put(to, blocks);
                }
            });
            return new PlantState(width, depth, out, trees);
        }
        List<Tree> moved = new ArrayList<>();
        if (to != null) {
            each(t -> {
                if (t.kind.equals(from)) {
                    moved.add(new Tree(to, t.x, t.z, t.turn, t.size));
                }
            });
        }
        return withTrees(moved, t -> t.kind.equals(from));
    }

    /** For a terrain of another size; the middle stays in the middle. */
    PlantState resized(float sizeX, float sizeZ) {
        PlantState out = empty(sizeX, sizeZ);
        if (out.width == width && out.depth == depth) {
            return this;
        }
        int ox = (width - out.width) / 2;
        int oz = (depth - out.depth) / 2;
        for (String kind : grass.keySet()) {
            float[] values = new float[out.width * out.depth];
            for (int i = 0; i < values.length; i++) {
                int x = i % out.width + ox;
                int z = i / out.width + oz;
                values[i] = x < 0 || z < 0 || x >= width || z >= depth ? 0f : grass(kind, x, z);
            }
            out = out.withGrass(kind, values, 0, 0, out.width - 1, out.depth - 1);
        }
        List<Tree> all = new ArrayList<>();
        each(all::add);
        return out.withTrees(all, t -> false);
    }

    /** What grows in a part of it, in metres from the corner (F3-184). */
    PlantState part(int x0, int z0, int width, int depth) {
        return new PlantState(width, depth).put(this, -x0, -z0);
    }

    /** With what grows on another ground, whose corner is there in metres from this one's; grass there is replaced. */
    PlantState put(PlantState other, int atX, int atZ) {
        PlantState out = this;
        int x0 = Math.max(0, atX);
        int z0 = Math.max(0, atZ);
        int x1 = Math.min(width, atX + other.width) - 1;
        int z1 = Math.min(depth, atZ + other.depth) - 1;
        for (String kind : other.grass.keySet()) {
            float[] values = out.grass(kind);
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    values[z * width + x] = other.grass(kind, x - atX, z - atZ);
                }
            }
            out = out.withGrass(kind, values, x0, z0, x1, z1);
        }
        float byX = atX + (other.width - width) / 2f;
        float byZ = atZ + (other.depth - depth) / 2f;
        List<Tree> all = new ArrayList<>();
        other.each(t -> all.add(new Tree(t.kind, t.x + byX, t.z + byZ, t.turn, t.size)));
        return out.withTrees(all, t -> false);
    }

    boolean isLike(PlantState other) {
        return width == other.width && depth == other.depth;
    }

    /** Calls back with the blocks that differ, in metres from the corner. */
    void different(PlantState other, TerrainState.Area each) {
        for (int i = 0; i < trees.length; i++) {
            boolean same = trees[i] == other.trees[i];
            for (String kind : grass.keySet()) {
                same &= block(kind, i) == other.block(kind, i);
            }
            for (String kind : other.grass.keySet()) {
                same &= block(kind, i) == other.block(kind, i);
            }
            if (!same) {
                each.at(i % across * SIZE, i / across * SIZE, (i % across + 1) * SIZE, (i / across + 1) * SIZE);
            }
        }
    }

    private byte[] block(String kind, int i) {
        byte[][] its = grass.get(kind);
        return its == null ? null : its[i];
    }

    boolean sameAs(PlantState other) {
        if (this == other) {
            return true;
        }
        if (!isLike(other) || !grass.keySet().equals(other.grass.keySet())) {
            return false;
        }
        for (int i = 0; i < trees.length; i++) {
            if (trees[i] != other.trees[i] && !Arrays.equals(trees[i], other.trees[i])) {
                return false;
            }
            for (String kind : grass.keySet()) {
                if (block(kind, i) != other.block(kind, i) && !Arrays.equals(block(kind, i), other.block(kind, i))) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The memory of what this has and the other does not. */
    long bytesBeside(PlantState other) {
        if (this == other) {
            return 0;
        }
        long out = 0;
        boolean like = isLike(other);
        for (int i = 0; i < trees.length; i++) {
            out += like && trees[i] == other.trees[i] ? 0 : 40L * trees[i].length;
            for (String kind : grass.keySet()) {
                out += block(kind, i) == null || like && block(kind, i) == other.block(kind, i) ? 0 : SIZE * SIZE;
            }
        }
        return out;
    }
}
