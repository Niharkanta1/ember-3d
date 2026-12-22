package dev.ember3d.tiles;

import com.badlogic.gdx.utils.IntIntMap;
import com.badlogic.gdx.utils.LongMap;

/**
 * What is painted in a tile map: a group for each cell and for each edge between two cells, by chunks of 16 x 16 cells
 * and one storey.
 */
final class TileGrid {

    static final int SIZE = 16;
    /** The furthest cell and storey. */
    static final int FAR = 8000;
    /** The three layers of a chunk: cells, walls along X on the -Z edge of a cell, walls along Z on its -X edge. */
    static final int CELLS = 0;
    static final int WALLS_X = 1;
    static final int WALLS_Z = 2;

    static final class Chunk {
        final int x;
        final int z;
        final int storey;
        final byte[][] layers = new byte[3][SIZE * SIZE];
        /** Pieces chosen by hand: by place (layer * 256 + cell), the piece's number * 4 + quarter turns; or null. */
        IntIntMap fixed;
        /** Its look or what is solid is no longer as painted. */
        boolean dirty;
        /** What was made of it. */
        Object built;

        Chunk(int x, int z, int storey) {
            this.x = x;
            this.z = z;
            this.storey = storey;
        }
    }

    final LongMap<Chunk> chunks = new LongMap<>();

    static long key(int chunkX, int chunkZ, int storey) {
        return (chunkX + 0x8000L) << 40 | (chunkZ + 0x8000L) << 16 | storey + 0x8000L;
    }

    Chunk chunk(int cellX, int cellZ, int storey) {
        return chunks.get(key(cellX >> 4, cellZ >> 4, storey));
    }

    static int place(int cellX, int cellZ) {
        return (cellZ & 15) << 4 | cellX & 15;
    }

    int get(int layer, int x, int z, int storey) {
        Chunk c = chunk(x, z, storey);
        return c == null ? 0 : c.layers[layer][place(x, z)] & 0xff;
    }

    /** The piece set by hand: its number * 4 + quarter turns, or -1. */
    int fixed(int layer, int x, int z, int storey) {
        Chunk c = chunk(x, z, storey);
        return c == null || c.fixed == null ? -1 : c.fixed.get(layer << 8 | place(x, z), -1);
    }

    void fix(int layer, int x, int z, int storey, int piece, int turn) {
        Chunk c = chunk(x, z, storey);
        if (c.fixed == null) {
            c.fixed = new IntIntMap();
        }
        c.fixed.put(layer << 8 | place(x, z), piece * 4 + turn);
        c.dirty = true;
    }

    /** Paints one place, forgets a piece set by hand there, and marks what looks different then. */
    void set(int layer, int x, int z, int storey, int group) {
        if (Math.abs(x) > FAR || Math.abs(z) > FAR || Math.abs(storey) > FAR) {
            throw new IllegalArgumentException("Cell " + x + ", " + z + ", storey " + storey
                    + " is further than " + FAR);
        }
        Chunk c = chunk(x, z, storey);
        if (c == null) {
            if (group == 0) {
                return;
            }
            c = new Chunk(x >> 4, z >> 4, storey);
            chunks.put(key(c.x, c.z, storey), c);
        }
        int place = place(x, z);
        boolean same = (c.layers[layer][place] & 0xff) == group;
        if (same && (c.fixed == null || !c.fixed.containsKey(layer << 8 | place))) {
            return;
        }
        c.layers[layer][place] = (byte) group;
        if (c.fixed != null) {
            c.fixed.remove(layer << 8 | place, 0);
        }
        c.dirty = true;
        for (int dz = -1; dz <= 1; dz++) {   // the neighbours' roles, and the posts at a wall's ends
            for (int dx = -1; dx <= 1; dx++) {
                Chunk near = chunk(x + dx, z + dz, storey);
                if (near != null) {
                    near.dirty = true;
                } else if (layer != CELLS && group != 0) {
                    post(x + dx, z + dz, storey, layer, x, z);
                }
            }
        }
    }

    /** A wall can end on a corner of a chunk that has nothing else: that chunk then draws its post. */
    private void post(int x, int z, int storey, int layer, int wallX, int wallZ) {
        if (x == wallX + (layer == WALLS_X ? 1 : 0) && z == wallZ + (layer == WALLS_Z ? 1 : 0)) {
            Chunk c = new Chunk(x >> 4, z >> 4, storey);
            c.dirty = true;
            chunks.put(key(c.x, c.z, storey), c);
        }
    }
}
