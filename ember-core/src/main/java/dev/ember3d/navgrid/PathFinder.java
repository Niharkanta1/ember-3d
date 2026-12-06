package dev.ember3d.navgrid;

import com.badlogic.gdx.utils.FloatArray;
import dev.ember3d.core.PublicApi;
import java.util.Objects;

/**
 * A* paths on a {@link NavGrid} (F3-025): eight neighbours, diagonal steps 1.4 times a straight one and never past a
 * blocked corner, step costs times the entered cell's cost, the octile distance as heuristic. Paths are smoothed by
 * default: a point is dropped when the straight line past it crosses only walkable cells of cost 1. Deterministic;
 * nothing allocates per search (the arrays are sized to the grid here).
 *
 * <pre>{@code
 * PathFinder finder = new PathFinder(grid);
 * NavPath path = new NavPath();
 * if (finder.find(x, z, goalX, goalZ, path)) { ... walk path.x(i), path.z(i) ... }
 * }</pre>
 */
@PublicApi
public final class PathFinder {

    private final NavGrid grid;
    private final int[] g;
    private final int[] parent;
    private final int[] seen;
    private final int[] closed;
    private final int[] trail;
    private final IntHeap open;
    private final FloatArray raw = new FloatArray(64);
    private int stamp;
    private boolean smoothing = true;
    private int maxNodes;

    public PathFinder(NavGrid grid) {
        this.grid = Objects.requireNonNull(grid, "grid");
        int cells = grid.width() * grid.depth();
        g = new int[cells];
        parent = new int[cells];
        seen = new int[cells];
        closed = new int[cells];
        trail = new int[cells];
        open = new IntHeap(cells * 8 + 1);
        maxNodes = cells;
    }

    public NavGrid grid() {
        return grid;
    }

    /** Whether paths are smoothed (default true); without, the path has one point per cell between start and goal. */
    public void setSmoothing(boolean smooth) {
        smoothing = smooth;
    }

    public boolean isSmoothing() {
        return smoothing;
    }

    /**
     * The most cells one search may expand (default: every cell of the grid); a search that needs more fails.
     *
     * @throws IllegalArgumentException if not positive
     */
    public void setMaxNodes(int nodes) {
        if (nodes <= 0) {
            throw new IllegalArgumentException("max nodes must be > 0 (was " + nodes + ")");
        }
        maxNodes = nodes;
    }

    public int getMaxNodes() {
        return maxNodes;
    }

    /**
     * Finds a path from (fromX, fromZ) to (toX, toZ) and writes it to {@code out}: the start point, the points between
     * and the goal point. A start inside a blocked cell searches from that cell anyway.
     *
     * @return false, with {@code out} cleared, when the start or goal is outside the grid, the goal cell is blocked,
     *         there is no way, or the search needed more than {@link #getMaxNodes()} cells
     */
    public boolean find(float fromX, float fromZ, float toX, float toZ, NavPath out) {
        Objects.requireNonNull(out, "out");
        out.clear();
        int sx = grid.cellX(fromX);
        int sz = grid.cellZ(fromZ);
        int tx = grid.cellX(toX);
        int tz = grid.cellZ(toZ);
        if (!grid.inside(sx, sz) || !grid.isWalkable(tx, tz)) {
            return false;
        }
        int w = grid.width();
        int start = sz * w + sx;
        int goal = tz * w + tx;
        if (++stamp == 0) {
            java.util.Arrays.fill(seen, 0);
            java.util.Arrays.fill(closed, 0);
            stamp = 1;
        }
        open.clear();
        g[start] = 0;
        parent[start] = -1;
        seen[start] = stamp;
        open.push(start, Neighbours.octile(sx, sz, tx, tz));
        int expanded = 0;
        boolean found = false;
        while (!open.isEmpty()) {
            int c = open.pop();
            if (closed[c] == stamp) {
                continue;   // a stale entry
            }
            closed[c] = stamp;
            if (c == goal) {
                found = true;
                break;
            }
            if (++expanded > maxNodes) {
                break;
            }
            int cx = c % w;
            int cz = c / w;
            for (int i = 0; i < 8; i++) {
                if (!Neighbours.allowed(grid, cx, cz, i)) {
                    continue;
                }
                int nx = cx + Neighbours.DX[i];
                int nz = cz + Neighbours.DZ[i];
                int n = nz * w + nx;
                if (closed[n] == stamp) {
                    continue;
                }
                int ng = g[c] + Neighbours.step(i) * grid.costAt(n);
                if (seen[n] != stamp || ng < g[n]) {
                    seen[n] = stamp;
                    g[n] = ng;
                    parent[n] = c;
                    open.push(n, ng + Neighbours.octile(nx, nz, tx, tz));
                }
            }
        }
        if (!found) {
            return false;
        }
        // the cells from the start to the goal
        int count = 0;
        for (int c = goal; c != -1; c = parent[c]) {
            trail[count++] = c;
        }
        raw.clear();
        raw.add(fromX, fromZ);
        for (int i = count - 2; i >= 1; i--) {
            int c = trail[i];
            raw.add(grid.centerX(c % w), grid.centerZ(c / w));
        }
        raw.add(toX, toZ);
        if (!smoothing) {
            out.points.addAll(raw);
            return true;
        }
        int n = raw.size / 2;
        float ax = raw.get(0);
        float az = raw.get(1);
        out.add(ax, az);
        for (int j = 2; j < n; j++) {
            float bx = raw.get(j * 2);
            float bz = raw.get(j * 2 + 1);
            if (!GridLine.clear(grid, ax, az, bx, bz)) {
                ax = raw.get(j * 2 - 2);
                az = raw.get(j * 2 - 1);
                out.add(ax, az);
            }
        }
        out.add(raw.get(n * 2 - 2), raw.get(n * 2 - 1));
        return true;
    }

    /** The cost in step units (10 per straight step on cost-1 cells) of the last path found; for tests. */
    int lastCost(float toX, float toZ) {
        return g[grid.cellZ(toZ) * grid.width() + grid.cellX(toX)];
    }
}
