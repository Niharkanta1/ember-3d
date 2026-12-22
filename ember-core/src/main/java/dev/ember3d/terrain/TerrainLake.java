package dev.ember3d.terrain;

import dev.ember3d.assets.MeshData;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

/**
 * Where one water of a terrain stands (F3-115): the cells that ground below its height reaches from its first place on,
 * or that lie in its outline. A cell counts when one of its corners is under water; the ground hides the rest of it.
 */
final class TerrainLake {

    /** A mesh has numbers for 65,536. */
    private static final int MOST_VERTICES = 60_000;

    final TerrainStyle.Water says;
    /** Its cells, row by row along X from {@link #x0} and {@link #z0}. */
    boolean[] cells = {};
    int x0;
    int z0;
    int width;
    int depth;
    /** The lowest ground in it, without the terrain's position. */
    float lowest;
    /** Whether it ends where the terrain does, and not at a shore. */
    boolean open;

    private final int allX;

    TerrainLake(TerrainData data, TerrainStyle.Water says) {
        this.says = says;
        allX = data.cellsX();
        BitSet wet = says.shape == null ? flood(data) : inside(data);
        if (!wet.isEmpty()) {
            crop(data, wet);
        }
    }

    boolean isEmpty() {
        return cells.length == 0;
    }

    boolean has(int cellX, int cellZ) {
        int x = cellX - x0;
        int z = cellZ - z0;
        return x >= 0 && z >= 0 && x < width && z < depth && cells[z * width + x];
    }

    /** From sample to sample along the edges of the triangles, so that no ridge is crossed. */
    private BitSet flood(TerrainData data) {
        int side = data.cellsX() + 1;
        int deep = data.cellsZ() + 1;
        BitSet cells = new BitSet();
        int x = Math.round(says.fromX / data.spacing() + data.cellsX() / 2f);
        int z = Math.round(says.fromZ / data.spacing() + data.cellsZ() / 2f);
        if (x < 0 || z < 0 || x >= side || z >= deep || data.height(x, z) >= says.height) {
            return cells;
        }
        BitSet seen = new BitSet(side * deep);
        int[] open = new int[1024];
        int count = 0;
        open[count++] = z * side + x;
        seen.set(z * side + x);
        while (count > 0) {
            int at = open[--count];
            x = at % side;
            z = at / side;
            mark(data, cells, x, z);
            if (count + 6 > open.length) {
                open = Arrays.copyOf(open, open.length * 2);
            }
            for (int k = 0; k < 6; k++) {
                int nx = x + (k == 0 || k == 4 ? 1 : k == 1 || k == 5 ? -1 : 0);
                int nz = z + (k == 2 || k == 4 ? 1 : k == 3 || k == 5 ? -1 : 0);
                int next = nz * side + nx;
                if (nx >= 0 && nz >= 0 && nx < side && nz < deep && !seen.get(next)
                        && data.height(nx, nz) < says.height) {
                    seen.set(next);
                    open[count++] = next;
                }
            }
        }
        return cells;
    }

    /** The cells round a sample under water. */
    private void mark(TerrainData data, BitSet cells, int x, int z) {
        for (int k = 0; k < 4; k++) {
            int cx = x - k % 2;
            int cz = z - k / 2;
            if (cx >= 0 && cz >= 0 && cx < data.cellsX() && cz < data.cellsZ()) {
                cells.set(cz * allX + cx);
            } else {
                open = true;
            }
        }
    }

    private BitSet inside(TerrainData data) {
        BitSet out = new BitSet();
        float[] p = says.shape;
        for (int z = 0; z < data.cellsZ(); z++) {
            float wz = (z + 0.5f - data.cellsZ() / 2f) * data.spacing();
            for (int x = 0; x < data.cellsX(); x++) {
                if (Math.min(Math.min(data.height(x, z), data.height(x + 1, z)),
                        Math.min(data.height(x, z + 1), data.height(x + 1, z + 1))) >= says.height) {
                    continue;
                }
                float wx = (x + 0.5f - data.cellsX() / 2f) * data.spacing();
                boolean in = false;
                for (int i = 0, j = p.length - 2; i < p.length; j = i, i += 2) {
                    if (p[i + 1] > wz != p[j + 1] > wz
                            && wx < (p[j] - p[i]) * (wz - p[i + 1]) / (p[j + 1] - p[i + 1]) + p[i]) {
                        in = !in;
                    }
                }
                if (in) {
                    out.set(z * allX + x);
                }
            }
        }
        return out;
    }

    private void crop(TerrainData data, BitSet wet) {
        x0 = Integer.MAX_VALUE;
        z0 = wet.nextSetBit(0) / allX;
        int x1 = 0;
        int z1 = 0;
        lowest = Float.MAX_VALUE;
        for (int i = wet.nextSetBit(0); i >= 0; i = wet.nextSetBit(i + 1)) {
            int x = i % allX;
            z1 = i / allX;
            x0 = Math.min(x0, x);
            x1 = Math.max(x1, x);
            lowest = Math.min(lowest, Math.min(Math.min(data.height(x, z1), data.height(x + 1, z1)),
                    Math.min(data.height(x, z1 + 1), data.height(x + 1, z1 + 1))));
        }
        width = x1 - x0 + 1;
        depth = z1 - z0 + 1;
        cells = new boolean[width * depth];
        for (int i = wet.nextSetBit(0); i >= 0; i = wet.nextSetBit(i + 1)) {
            cells[(i / allX - z0) * width + i % allX - x0] = true;
        }
    }

    private boolean at(int x, int z) {
        return x >= 0 && x < width && z >= 0 && z < depth && cells[z * width + x];
    }

    /**
     * Its surface round the middle of its rectangle: each row's stretches as flat strips. The strips have corners
     * wherever those beside them have, so that nothing shows between them.
     *
     * @param y the height of all of it
     */
    List<MeshData> surface(float spacing, float y) {
        List<MeshData> out = new ArrayList<>();
        Strips strips = new Strips(spacing, y);
        for (int z = 0; z < depth; z++) {
            if (strips.vertices > MOST_VERTICES - 4 * width) {
                out.add(strips.mesh());
                strips = new Strips(spacing, y);
            }
            for (int x = 0; x < width; x++) {
                if (at(x, z)) {
                    int end = x + 1;
                    while (at(end, z)) {
                        end++;
                    }
                    strips.add(x, end, z);
                    x = end;
                }
            }
        }
        if (strips.vertices > 0) {
            out.add(strips.mesh());
        }
        return out;
    }

    private final class Strips {
        final float spacing;
        final float y;
        float[] places = new float[3 * 256];
        short[] indices = new short[3 * 256];
        int vertices;
        int count;

        Strips(float spacing, float y) {
            this.spacing = spacing;
            this.y = y;
        }

        /** Whether a stretch ends at a corner of the row beside. */
        private boolean ends(int x, int z) {
            return at(x - 1, z) != at(x, z);
        }

        void add(int from, int to, int z) {
            int near = vertex(from, z);
            int far = vertex(from, z + 1);
            for (int x = from + 1; x <= to; x++) {
                boolean last = x == to;
                if (last || ends(x, z - 1)) {
                    int next = vertex(x, z);
                    triangle(near, far, next);
                    near = next;
                }
                if (last || ends(x, z + 1)) {
                    int next = vertex(x, z + 1);
                    triangle(near, far, next);
                    far = next;
                }
            }
        }

        private int vertex(int x, int z) {
            if (vertices * 3 + 3 > places.length) {
                places = Arrays.copyOf(places, places.length * 2);
            }
            places[vertices * 3] = (x - width / 2f) * spacing;
            places[vertices * 3 + 1] = y;
            places[vertices * 3 + 2] = (z - depth / 2f) * spacing;
            return vertices++;
        }

        private void triangle(int a, int b, int c) {
            if (count + 3 > indices.length) {
                indices = Arrays.copyOf(indices, indices.length * 2);
            }
            indices[count++] = (short) a;
            indices[count++] = (short) b;
            indices[count++] = (short) c;
        }

        MeshData mesh() {
            MeshData out = new MeshData();
            out.positions = places;
            out.normals = new float[vertices * 3];
            out.colours = new float[vertices * 4];
            for (int i = 0; i < vertices; i++) {
                out.normals[i * 3 + 1] = 1f;
            }
            Arrays.fill(out.colours, 1f);
            out.indices = indices;
            out.vertexCount = vertices;
            out.indexCount = count;
            return out;
        }
    }
}
