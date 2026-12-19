package dev.ember3d.navgrid;

/**
 * The links between the cells of one {@link NavGrid} for one {@link NavAgent} (F3-086), from the heights when asked:
 * that is one subtraction, so nothing is stored. A diagonal is only ever walked, with level ground on both sides of it;
 * drops and jumps go straight over an edge. Without an agent or heights every allowed step is a walk, as before.
 */
final class Links {

    static final int NONE = 0;
    static final int WALK = 1;
    static final int DROP = 2;
    static final int JUMP = 3;
    /** Rounding in the heights, metres. */
    private static final float SLACK = 0.001f;
    private static final float ROOT2 = 1.41421356f;

    private final NavGrid grid;
    /** Null when every allowed step is a walk. */
    private float[] heights;
    private float walk;
    private float walkDiagonal;
    private float drop;
    private float jump;
    private final int[] factor = {1, 1, 1, 1};

    Links(NavGrid grid) {
        this.grid = grid;
    }

    /** Takes the agent's settings as they are now; null for none. */
    void use(NavAgent agent) {
        heights = null;
        factor[DROP] = 1;
        factor[JUMP] = 1;
        if (agent == null) {
            return;
        }
        agent.check();
        heights = grid.heights();
        walk = walk(agent, grid.cellSize());
        walkDiagonal = walk(agent, grid.cellSize() * ROOT2);
        drop = agent.maxDrop + SLACK;
        jump = agent.jumpHeight + SLACK;
        factor[DROP] = agent.dropCost;
        factor[JUMP] = agent.jumpCost;
    }

    /** The most two cells so far apart may differ to be walked between. */
    static float walk(NavAgent agent, float apart) {
        return Math.max(agent.stepHeight, apart * agent.rise()) + SLACK;
    }

    boolean flat() {
        return heights == null;
    }

    /** What a step of this kind costs, as so many steps on foot. */
    int factor(int kind) {
        return factor[kind];
    }

    /** The most one step of the last agent can cost, in {@link Neighbours} units. */
    int highestCost() {
        return Math.max(Neighbours.DIAGONAL, Neighbours.STRAIGHT * Math.max(factor[DROP], factor[JUMP]))
                * grid.highestCost();
    }

    /** The link from (x, z) to its neighbour in direction {@code i}, or with {@code back} from there to (x, z). */
    int kind(int x, int z, int i, boolean back) {
        int nx = x + Neighbours.DX[i];
        int nz = z + Neighbours.DZ[i];
        int w = grid.width();
        if (nx < 0 || nz < 0 || nx >= w || nz >= grid.depth()) {
            return NONE;
        }
        int n = nz * w + nx;
        if (!grid.open(n)) {
            return NONE;
        }
        if (i < 4) {
            if (heights == null) {
                return WALK;
            }
            float up = heights[n] - heights[z * w + x];
            if (back) {
                up = -up;
            }
            if (Math.abs(up) <= walk) {
                return WALK;
            }
            return up < 0f ? -up <= drop ? DROP : NONE : up <= jump ? JUMP : NONE;   // NONE for NaN
        }
        int a = z * w + nx;
        int b = nz * w + x;
        if (!grid.open(a) || !grid.open(b)) {
            return NONE;
        }
        if (heights == null) {
            return WALK;
        }
        float h = heights[z * w + x];
        float hn = heights[n];
        float ha = heights[a];
        float hb = heights[b];
        return Math.abs(hn - h) <= walkDiagonal && Math.abs(ha - h) <= walk && Math.abs(hb - h) <= walk
                && Math.abs(hn - ha) <= walk && Math.abs(hn - hb) <= walk ? WALK : NONE;
    }
}
