package dev.ember3d.navgrid;

import com.badlogic.gdx.math.Vector2;
import dev.ember3d.core.PublicApi;
import java.util.Objects;

/**
 * The way to one goal from every cell of a {@link NavGrid} (F3-025), shared by every agent heading there: the
 * distance of each cell (Dijkstra over eight neighbours, with {@link PathFinder}'s step costs and corner rule) and
 * the direction to its best neighbour. Call {@link #update()} each step after {@link #setGoal}; it rebuilds only
 * when the goal's cell or the grid changed. Nothing allocates after construction.
 *
 * <pre>{@code
 * toPlayer.setGoal(playerX, playerZ);
 * toPlayer.update();
 * toPlayer.direction(enemyX, enemyZ, dir);   // dir.x is X, dir.y is Z
 * }</pre>
 */
@PublicApi
public final class FlowField {

    /** How many cells around a blocked goal cell are searched for open cells to stand in for it. */
    static final int GOAL_SEARCH = 4;

    private final NavGrid grid;
    private final int[] distance;
    private final IntHeap heap;
    private int goal = -1;
    private int builtGoal = -2;
    private int builtVersion;
    private int rebuilds;

    public FlowField(NavGrid grid) {
        this.grid = Objects.requireNonNull(grid, "grid");
        int cells = grid.width() * grid.depth();
        distance = new int[cells];
        heap = new IntHeap(cells * 8 + 1);
        java.util.Arrays.fill(distance, Neighbours.UNREACHED);
    }

    public NavGrid grid() {
        return grid;
    }

    /**
     * Sets the goal to the cell containing (x, z); a point outside the grid makes every cell unreachable. A blocked goal
     * cell (a target standing against a wall, inside the agents' clearance) is replaced by the nearest open cells
     * within four cells of it (F3-033), which all count as the goal; a goal farther from open ground than that makes
     * every cell unreachable.
     */
    public void setGoal(float x, float z) {
        int cx = grid.cellX(x);
        int cz = grid.cellZ(z);
        goal = grid.inside(cx, cz) ? cz * grid.width() + cx : -1;
    }

    /** Whether the goal is the cell containing (x, z). */
    public boolean isGoal(float x, float z) {
        int cx = grid.cellX(x);
        int cz = grid.cellZ(z);
        return goal >= 0 && grid.inside(cx, cz) && cz * grid.width() + cx == goal;
    }

    /** Rebuilds the field if the goal cell or the grid changed since the last build; returns whether it rebuilt. */
    public boolean update() {
        if (goal == builtGoal && grid.version() == builtVersion) {
            return false;
        }
        rebuild();
        return true;
    }

    /** How many times the field was rebuilt (debug, tests). */
    public int rebuilds() {
        return rebuilds;
    }

    private void rebuild() {
        builtGoal = goal;
        builtVersion = grid.version();
        rebuilds++;
        java.util.Arrays.fill(distance, Neighbours.UNREACHED);
        if (goal < 0) {
            return;
        }
        int w = grid.width();
        heap.clear();
        if (grid.open(goal)) {
            distance[goal] = 0;
            heap.push(goal, 0);
        } else {
            seedAround(goal % w, goal / w);
        }
        while (!heap.isEmpty()) {
            int c = heap.pop();
            int d = heap.poppedKey;
            if (d > distance[c]) {
                continue;   // a stale entry
            }
            int cx = c % w;
            int cz = c / w;
            int enter = grid.costAt(c);   // an agent in a neighbour pays to enter this cell
            for (int i = 0; i < 8; i++) {
                if (!Neighbours.allowed(grid, cx, cz, i)) {
                    continue;
                }
                int n = (cz + Neighbours.DZ[i]) * w + cx + Neighbours.DX[i];
                int nd = d + Neighbours.step(i) * enter;
                if (nd < distance[n]) {
                    distance[n] = nd;
                    heap.push(n, nd);
                }
            }
        }
    }

    /** Seeds the open cells of the nearest ring around a blocked goal cell that has any, up to GOAL_SEARCH. */
    private void seedAround(int gx, int gz) {
        int w = grid.width();
        for (int r = 1; r <= GOAL_SEARCH; r++) {
            boolean found = false;
            for (int z = gz - r; z <= gz + r; z++) {
                for (int x = gx - r; x <= gx + r; x++) {
                    if (Math.max(Math.abs(x - gx), Math.abs(z - gz)) != r || !grid.inside(x, z)) {
                        continue;   // only the ring's edge
                    }
                    int c = z * w + x;
                    if (grid.open(c)) {
                        distance[c] = 0;
                        heap.push(c, 0);
                        found = true;
                    }
                }
            }
            if (found) {
                return;
            }
        }
    }

    /**
     * Writes the unit direction on XZ towards the goal from the cell containing (x, z) into {@code out} ({@code out.x}
     * is X, {@code out.y} is Z): towards the neighbour whose distance plus the step to it is lowest. (0, 0) in the goal
     * cell.
     *
     * @return false, with (0, 0), when the cell is blocked, outside or cannot reach the goal
     */
    public boolean direction(float x, float z, Vector2 out) {
        out.set(0f, 0f);
        int cx = grid.cellX(x);
        int cz = grid.cellZ(z);
        if (!grid.inside(cx, cz)) {
            return false;
        }
        int w = grid.width();
        int c = cz * w + cx;
        int here = distance[c];
        if (here == Neighbours.UNREACHED) {
            return false;
        }
        if (here == 0) {
            return true;
        }
        long best = Long.MAX_VALUE;
        int bi = -1;
        for (int i = 0; i < 8; i++) {
            if (!Neighbours.allowed(grid, cx, cz, i)) {
                continue;
            }
            int n = (cz + Neighbours.DZ[i]) * w + cx + Neighbours.DX[i];
            if (distance[n] == Neighbours.UNREACHED) {
                continue;
            }
            long total = (long) distance[n] + (long) Neighbours.step(i) * grid.costAt(n);
            if (total < best) {
                best = total;
                bi = i;
            }
        }
        if (bi < 0) {
            return false;
        }
        out.set(Neighbours.DX[bi], Neighbours.DZ[bi]).nor();
        return true;
    }

    /** The length of the way from the cell containing (x, z) to the goal in metres, or positive infinity. */
    public float distance(float x, float z) {
        int cx = grid.cellX(x);
        int cz = grid.cellZ(z);
        if (!grid.inside(cx, cz)) {
            return Float.POSITIVE_INFINITY;
        }
        int d = distance[cz * grid.width() + cx];
        return d == Neighbours.UNREACHED ? Float.POSITIVE_INFINITY
                : d * grid.cellSize() / Neighbours.STRAIGHT;
    }

    /** Whether the cell containing (x, z) has a way to the goal. */
    public boolean reachable(float x, float z) {
        return distance(x, z) != Float.POSITIVE_INFINITY;
    }
}
