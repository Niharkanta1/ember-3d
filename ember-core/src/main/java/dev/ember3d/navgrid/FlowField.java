package dev.ember3d.navgrid;

import com.badlogic.gdx.math.Vector2;
import dev.ember3d.core.PublicApi;
import java.util.Objects;

/**
 * The way to one goal from every cell of a {@link NavGrid} (F3-025), shared by every agent heading there: the
 * distance of each cell (Dijkstra over eight neighbours, with {@link PathFinder}'s step costs and corner rule) and
 * the direction to its best neighbour. Call {@link #update()} each step after {@link #setGoal}; it rebuilds only
 * when the goal's cell or the grid changed. Nothing allocates after construction, unless cells or links come to cost
 * more than before.
 *
 * <p>With a {@link NavAgent} it follows the links of a grid with heights (F3-086): ways lead down edges that cannot be
 * climbed back. A large grid is rebuilt over several steps by {@link #update(int)}; until that is done the field
 * before it still serves, also when the grid {@linkplain NavGrid#moveBy moves}.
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
    private final NavAgent agent;
    private final Links links;
    private final BucketQueue queue;
    /** The finished field, and how far the grid had moved when it was started. */
    private int[] distance;
    private int movedX;
    private int movedZ;
    /** The field being made. */
    private int[] next;
    private int nextMovedX;
    private int nextMovedZ;
    private boolean building;
    /** The goal's cell, counted from where the grid first was. */
    private boolean hasGoal;
    private int goalX;
    private int goalZ;
    /** What the field started last is for. */
    private boolean started;
    private boolean startedHasGoal;
    private int startedGoalX;
    private int startedGoalZ;
    private int startedVersion;
    private int rebuilds;

    /** A field that takes every open cell as level. */
    public FlowField(NavGrid grid) {
        this(grid, null);
    }

    /**
     * A field for one kind of walker over the grid's heights, if it has any; changes to {@code agent} count from the
     * next rebuild on.
     *
     * @param agent null: every open cell is level
     * @throws IllegalArgumentException if a value of the agent is out of range
     */
    public FlowField(NavGrid grid, NavAgent agent) {
        this.grid = Objects.requireNonNull(grid, "grid");
        this.agent = agent;
        links = new Links(grid);
        links.use(agent);
        int cells = grid.width() * grid.depth();
        distance = new int[cells];
        next = new int[cells];
        queue = new BucketQueue(cells);
        java.util.Arrays.fill(distance, Neighbours.UNREACHED);
    }

    public NavGrid grid() {
        return grid;
    }

    /**
     * Sets the goal to the cell containing (x, z); a point outside the grid makes every cell unreachable. A blocked
     * goal cell (a target standing against a wall, inside the agents' clearance) is replaced by the nearest open cells
     * within four cells of it (F3-033), which all count as the goal; a goal farther from open ground than that makes
     * every cell unreachable.
     */
    public void setGoal(float x, float z) {
        int cx = grid.cellX(x);
        int cz = grid.cellZ(z);
        hasGoal = grid.inside(cx, cz);
        goalX = hasGoal ? cx + grid.movedX() : 0;
        goalZ = hasGoal ? cz + grid.movedZ() : 0;
    }

    /** Whether the goal is the cell containing (x, z). */
    public boolean isGoal(float x, float z) {
        int cx = grid.cellX(x);
        int cz = grid.cellZ(z);
        return hasGoal && grid.inside(cx, cz) && cx + grid.movedX() == goalX && cz + grid.movedZ() == goalZ;
    }

    /** Rebuilds the field if the goal cell or the grid changed since the last build; returns whether it rebuilt. */
    public boolean update() {
        return update(Integer.MAX_VALUE);
    }

    /**
     * As {@link #update()}, but goes over at most {@code cells} cells and takes the rebuild up again in the next call
     * (F3-086). A rebuild once started is finished first, for the goal it was started with.
     *
     * @return whether a rebuild was finished: the field now leads to its goal
     * @throws IllegalArgumentException if {@code cells} is not positive
     */
    public boolean update(int cells) {
        if (cells <= 0) {
            throw new IllegalArgumentException("cells must be > 0 (was " + cells + ")");
        }
        if (building ? nextMovedX != grid.movedX() || nextMovedZ != grid.movedZ() : stale()) {
            start();
        }
        if (!building || !spread(cells)) {
            return false;
        }
        building = false;
        int[] old = distance;
        distance = next;
        next = old;
        movedX = nextMovedX;
        movedZ = nextMovedZ;
        rebuilds++;
        return true;
    }

    /** Whether a rebuild is under way or due: {@link #update(int)} has something to do. */
    public boolean isPending() {
        return building || stale();
    }

    private boolean stale() {
        return !started || hasGoal != startedHasGoal || goalX != startedGoalX || goalZ != startedGoalZ
                || grid.version() != startedVersion;
    }

    /** How many times the field was rebuilt (debug, tests). */
    public int rebuilds() {
        return rebuilds;
    }

    private void start() {
        started = true;
        startedHasGoal = hasGoal;
        startedGoalX = goalX;
        startedGoalZ = goalZ;
        startedVersion = grid.version();
        nextMovedX = grid.movedX();
        nextMovedZ = grid.movedZ();
        building = true;
        java.util.Arrays.fill(next, Neighbours.UNREACHED);
        links.use(agent);
        queue.clear(links.highestCost());
        int gx = goalX - nextMovedX;
        int gz = goalZ - nextMovedZ;
        if (!hasGoal || !grid.inside(gx, gz)) {   // the grid may have moved away from it
            return;
        }
        int goal = gz * grid.width() + gx;
        if (grid.open(goal)) {
            next[goal] = 0;
            queue.put(goal, 0);
        } else {
            seedAround(gx, gz);
        }
    }

    /** Goes on from the nearest cells not yet done, over at most so many; true when none is left. */
    private boolean spread(int cells) {
        int w = grid.width();
        int depth = grid.depth();
        for (int left = cells; left > 0 && !queue.isEmpty(); left--) {
            int c = queue.take();
            int d = next[c];
            int cx = c % w;
            int cz = c / w;
            int enter = grid.costAt(c);   // an agent in a neighbour pays to enter this cell
            for (int i = 0; i < 8; i++) {
                int nx = cx + Neighbours.DX[i];
                int nz = cz + Neighbours.DZ[i];
                if (nx < 0 || nz < 0 || nx >= w || nz >= depth) {
                    continue;
                }
                int n = nz * w + nx;
                int before = next[n];
                int step = Neighbours.step(i) * enter;
                if (before <= d + step) {
                    continue;   // most: not worth a look at the link
                }
                int kind = links.kind(cx, cz, i, true);
                if (kind == Links.NONE) {
                    continue;
                }
                int nd = d + step * links.factor(kind);
                if (nd < before) {
                    if (before != Neighbours.UNREACHED) {
                        queue.remove(n, before);
                    }
                    next[n] = nd;
                    queue.put(n, nd);
                }
            }
        }
        return queue.isEmpty();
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
                        next[c] = 0;
                        queue.put(c, 0);
                        found = true;
                    }
                }
            }
            if (found) {
                return;
            }
        }
    }

    /** The finished distance of a cell of the grid as it lies now. */
    private int distanceAt(int cx, int cz) {
        int x = cx + grid.movedX() - movedX;
        int z = cz + grid.movedZ() - movedZ;
        return grid.inside(x, z) ? distance[z * grid.width() + x] : Neighbours.UNREACHED;
    }

    /**
     * Writes the unit direction on XZ towards the goal from the cell containing (x, z) into {@code out} ({@code out.x}
     * is X, {@code out.y} is Z): towards the neighbour whose distance plus the step to it is lowest. (0, 0) in the
     * goal cell.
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
        int here = distanceAt(cx, cz);
        if (here == Neighbours.UNREACHED) {
            return false;
        }
        if (here == 0) {
            return true;
        }
        int w = grid.width();
        long best = Long.MAX_VALUE;
        int bi = -1;
        for (int i = 0; i < 8; i++) {
            int kind = links.kind(cx, cz, i, false);
            if (kind == Links.NONE) {
                continue;
            }
            int nx = cx + Neighbours.DX[i];
            int nz = cz + Neighbours.DZ[i];
            int there = distanceAt(nx, nz);
            if (there == Neighbours.UNREACHED) {
                continue;
            }
            long total = there + (long) Neighbours.step(i) * grid.costAt(nz * w + nx) * links.factor(kind);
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

    /**
     * The length of the way from the cell containing (x, z) to the goal in metres, or positive infinity. Cells of
     * higher cost, drops and jumps count as that much longer.
     */
    public float distance(float x, float z) {
        int cx = grid.cellX(x);
        int cz = grid.cellZ(z);
        int d = grid.inside(cx, cz) ? distanceAt(cx, cz) : Neighbours.UNREACHED;
        return d == Neighbours.UNREACHED ? Float.POSITIVE_INFINITY
                : d * grid.cellSize() / Neighbours.STRAIGHT;
    }

    /** Whether the cell containing (x, z) has a way to the goal. */
    public boolean reachable(float x, float z) {
        return distance(x, z) != Float.POSITIVE_INFINITY;
    }
}
