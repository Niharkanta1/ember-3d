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
 *
 * Over a grid with heights give a {@link NavAgent} (F3-086): steps then follow its links, drops and jumps cost what it
 * says, and the path keeps a point on either side of each.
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
    private final Links links;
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
        links = new Links(grid);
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
        return find(null, fromX, fromZ, toX, toZ, out);
    }

    /**
     * As {@link #find(float, float, float, float, NavPath)}, over the grid's heights as {@code agent} can walk, drop and
     * jump. Null ignores the heights.
     *
     * @throws IllegalArgumentException if a value of the agent is out of range
     */
    public boolean find(NavAgent agent, float fromX, float fromZ, float toX, float toZ, NavPath out) {
        Objects.requireNonNull(out, "out");
        links.use(agent);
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
                int nx = cx + Neighbours.DX[i];
                int nz = cz + Neighbours.DZ[i];
                if (!grid.inside(nx, nz)) {
                    continue;
                }
                int n = nz * w + nx;
                if (closed[n] == stamp) {
                    continue;
                }
                int kind = links.kind(cx, cz, i, false);
                if (kind == Links.NONE) {
                    continue;
                }
                int ng = g[c] + Neighbours.step(i) * grid.costAt(n) * links.factor(kind);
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
        int n = raw.size / 2;
        int anchor = 0;
        add(out, 0, count, Links.WALK);
        for (int j = 1; j < n; j++) {
            int kind = count < 2 ? Links.WALK : kindTo(count - 1 - j);
            if (!smoothing) {
                add(out, j, count, kind);
            } else if (kind != Links.WALK) {
                if (j - 1 > anchor) {
                    add(out, j - 1, count, Links.WALK);
                }
                add(out, j, count, kind);
                anchor = j;
            } else if (j - 1 > anchor && !GridLine.clear(grid, links, raw.get(anchor * 2), raw.get(anchor * 2 + 1),
                    raw.get(j * 2), raw.get(j * 2 + 1))) {
                add(out, j - 1, count, Links.WALK);
                anchor = j - 1;
            }
        }
        if (smoothing && anchor < n - 1) {
            add(out, n - 1, count, Links.WALK);
        }
        return true;
    }

    /** The link between the cells {@code i + 1} and {@code i} of the trail, which runs from the goal back. */
    private int kindTo(int i) {
        if (links.flat()) {
            return Links.WALK;
        }
        int w = grid.width();
        int c = trail[i + 1];
        int dx = trail[i] % w - c % w;
        int dz = trail[i] / w - c / w;
        for (int d = 0; d < 8; d++) {
            if (Neighbours.DX[d] == dx && Neighbours.DZ[d] == dz) {
                return links.kind(c % w, c / w, d, false);
            }
        }
        throw new IllegalStateException("cells of a path must be neighbours");
    }

    /** Adds raw point {@code j} of a trail of {@code count} cells. */
    private void add(NavPath out, int j, int count, int kind) {
        float y = 0f;
        if (!links.flat()) {
            int c = trail[Math.max(0, count - 1 - j)];
            y = grid.height(c % grid.width(), c / grid.width());
        }
        out.add(raw.get(j * 2), y, raw.get(j * 2 + 1), kind);
    }

    /** The cost in step units (10 per straight step on cost-1 cells) of the last path found; for tests. */
    int lastCost(float toX, float toZ) {
        return g[grid.cellZ(toZ) * grid.width() + grid.cellX(toX)];
    }
}
