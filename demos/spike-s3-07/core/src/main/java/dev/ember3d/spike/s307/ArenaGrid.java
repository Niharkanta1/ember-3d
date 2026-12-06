package dev.ember3d.spike.s307;

/**
 * Spike S3-07 (throwaway): the arena's walk grid and a flow field towards one goal cell, the prototype of
 * {@code ember.navgrid} (ADR3-008). Cells are square on the XZ plane; the field is a 4-neighbour breadth-first
 * distance, and a mover reads its direction from the 8 neighbours (diagonals only past two open sides).
 */
final class ArenaGrid {

    static final int UNREACHED = Integer.MAX_VALUE;

    final int width;
    final int depth;
    final float cell;
    final float originX;
    final float originZ;
    private final boolean[] blocked;
    private final int[] distance;
    private final int[] queue;
    private int goal = -1;

    ArenaGrid(int width, int depth, float cell, float originX, float originZ) {
        this.width = width;
        this.depth = depth;
        this.cell = cell;
        this.originX = originX;
        this.originZ = originZ;
        blocked = new boolean[width * depth];
        distance = new int[width * depth];
        queue = new int[width * depth];
    }

    /** Blocks every cell whose centre lies inside the box (min/max on X and Z), grown by {@code margin}. */
    void block(float minX, float minZ, float maxX, float maxZ, float margin) {
        for (int z = 0; z < depth; z++) {
            float cz = originZ + (z + 0.5f) * cell;
            if (cz < minZ - margin || cz > maxZ + margin) {
                continue;
            }
            for (int x = 0; x < width; x++) {
                float cx = originX + (x + 0.5f) * cell;
                if (cx >= minX - margin && cx <= maxX + margin) {
                    blocked[z * width + x] = true;
                }
            }
        }
    }

    boolean blocked(int x, int z) {
        return x < 0 || z < 0 || x >= width || z >= depth || blocked[z * width + x];
    }

    int cellX(float worldX) {
        return (int) Math.floor((worldX - originX) / cell);
    }

    int cellZ(float worldZ) {
        return (int) Math.floor((worldZ - originZ) / cell);
    }

    int goal() {
        return goal;
    }

    /** Recomputes the field towards the cell at (x, z). */
    void flowTo(int gx, int gz) {
        java.util.Arrays.fill(distance, UNREACHED);
        if (blocked(gx, gz)) {
            goal = -1;
            return;
        }
        goal = gz * width + gx;
        int head = 0;
        int tail = 0;
        distance[goal] = 0;
        queue[tail++] = goal;
        while (head < tail) {
            int c = queue[head++];
            int cx = c % width;
            int cz = c / width;
            int next = distance[c] + 1;
            if (cx > 0) {
                tail = visit(c - 1, next, tail);
            }
            if (cx < width - 1) {
                tail = visit(c + 1, next, tail);
            }
            if (cz > 0) {
                tail = visit(c - width, next, tail);
            }
            if (cz < depth - 1) {
                tail = visit(c + width, next, tail);
            }
        }
    }

    private int visit(int c, int d, int tail) {
        if (!blocked[c] && distance[c] == UNREACHED) {
            distance[c] = d;
            queue[tail++] = c;
        }
        return tail;
    }

    int distance(int x, int z) {
        return blocked(x, z) ? UNREACHED : distance[z * width + x];
    }

    /**
     * Writes the unit direction (x, z) a mover in cell (x, z) should take into {@code out}; (0, 0) at the goal or
     * when unreachable. Returns false when the cell has no way to the goal.
     */
    boolean direction(int x, int z, float[] out) {
        out[0] = 0f;
        out[1] = 0f;
        int here = distance(x, z);
        if (here == UNREACHED) {
            return false;
        }
        int best = here;
        int bx = 0;
        int bz = 0;
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                if (dx != 0 && dz != 0 && (blocked(x + dx, z) || blocked(x, z + dz))) {
                    continue;   // no corner cutting
                }
                int d = distance(x + dx, z + dz);
                // diagonals count as 1.4 steps: compare d * 10 + (diagonal ? 4 : 0)
                if (d != UNREACHED && d * 10 + (dx != 0 && dz != 0 ? 4 : 0) < best * 10) {
                    best = d;
                    bx = dx;
                    bz = dz;
                }
            }
        }
        if (bx == 0 && bz == 0) {
            return true;
        }
        float len = (float) Math.sqrt(bx * bx + bz * bz);
        out[0] = bx / len;
        out[1] = bz / len;
        return true;
    }
}
