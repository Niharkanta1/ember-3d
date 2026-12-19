package dev.ember3d.navgrid;

import dev.ember3d.core.PublicApi;

/**
 * A grid of square cells on the XZ plane (F3-025): each cell is walkable or blocked and has a cost from 1 (open
 * ground) to 255 (avoid if possible). Cell (0, 0) has its corner at ({@link #originX()}, {@link #originZ()}); cell
 * (x, z) covers {@code originX + x * cellSize} to {@code originX + (x + 1) * cellSize} on X, and likewise on Z.
 * Cells outside the grid read as blocked. Every change bumps {@link #version()}, which {@link FlowField} watches.
 *
 * <p>With {@link #enableHeights() heights} (F3-086) each cell also has a height, and what joins it to a neighbour, on
 * foot, down an edge or up one, follows from the two heights and a {@link NavAgent}. One floor only: no cell has two
 * heights. {@link #addObstacle Obstacles} block cells on top of what is marked, and {@link #moveBy} moves the grid over
 * a large world.
 *
 * <pre>{@code
 * NavGrid grid = new NavGrid(64, 64, 0.5f, -16f, -16f);   // 32 x 32 m
 * new NavGridBuilder(collision, world).agentRadius(0.4f).build(grid);
 * }</pre>
 */
@PublicApi
public final class NavGrid {

    /** The highest cell cost. */
    public static final int MAX_COST = 255;
    private static final LinkKind[] KINDS = LinkKind.values();
    private static final byte MARKED = (byte) 0x80;
    private static final int MOST_OBSTACLES = 0x7f;

    private final int width;
    private final int depth;
    private final float cellSize;
    private float originX;
    private float originZ;
    /** 0 for an open cell: {@link #MARKED} if marked blocked, plus the number of obstacles on it. */
    private final byte[] shut;
    private final byte[] cost;
    /** Null without heights. */
    private float[] heights;
    private final Links links = new Links(this);
    private int highestCost = 1;
    private int version;
    private int movedX;
    private int movedZ;

    /**
     * A grid of {@code width x depth} walkable cells of cost 1.
     *
     * @throws IllegalArgumentException if a size is not positive or the grid has more than 2^24 cells
     */
    public NavGrid(int width, int depth, float cellSize, float originX, float originZ) {
        if (width <= 0 || depth <= 0 || (long) width * depth > (1 << 24)) {
            throw new IllegalArgumentException("grid size must be positive and at most 2^24 cells (was " + width
                    + " x " + depth + ")");
        }
        if (!(cellSize > 0f) || Float.isInfinite(cellSize)) {
            throw new IllegalArgumentException("cell size must be > 0 (was " + cellSize + ")");
        }
        if (!Float.isFinite(originX) || !Float.isFinite(originZ)) {
            throw new IllegalArgumentException("origin must be finite");
        }
        this.width = width;
        this.depth = depth;
        this.cellSize = cellSize;
        this.originX = originX;
        this.originZ = originZ;
        shut = new byte[width * depth];
        cost = new byte[width * depth];
        fill(true);
    }

    public int width() {
        return width;
    }

    public int depth() {
        return depth;
    }

    /** Cell size in metres. */
    public float cellSize() {
        return cellSize;
    }

    public float originX() {
        return originX;
    }

    public float originZ() {
        return originZ;
    }

    /** The cell column of world X; may be outside the grid. */
    public int cellX(float x) {
        return (int) Math.floor((x - originX) / cellSize);
    }

    /** The cell row of world Z; may be outside the grid. */
    public int cellZ(float z) {
        return (int) Math.floor((z - originZ) / cellSize);
    }

    /** World X of the centre of column {@code cellX}. */
    public float centerX(int cellX) {
        return originX + (cellX + 0.5f) * cellSize;
    }

    /** World Z of the centre of row {@code cellZ}. */
    public float centerZ(int cellZ) {
        return originZ + (cellZ + 0.5f) * cellSize;
    }

    public boolean inside(int cellX, int cellZ) {
        return cellX >= 0 && cellZ >= 0 && cellX < width && cellZ < depth;
    }

    /** Whether the cell can be walked; false outside the grid. */
    public boolean isWalkable(int cellX, int cellZ) {
        return inside(cellX, cellZ) && shut[cellZ * width + cellX] == 0;
    }

    /**
     * Marks a cell open or blocked; an open one with an {@link #addObstacle obstacle} on it stays blocked until that is
     * gone.
     *
     * @throws IndexOutOfBoundsException outside the grid
     */
    public void setWalkable(int cellX, int cellZ, boolean walkable) {
        int i = index(cellX, cellZ);
        byte to = (byte) (shut[i] & MOST_OBSTACLES | (walkable ? 0 : MARKED));
        if (shut[i] != to) {
            shut[i] = to;
            version++;
        }
    }

    /** The cell's cost, 1-255 (also for blocked cells); 1 outside the grid. */
    public int cost(int cellX, int cellZ) {
        return inside(cellX, cellZ) ? (cost[cellZ * width + cellX] & 0xff) + 1 : 1;
    }

    /**
     * Sets how expensive the cell is to enter: 1 is open ground, up to {@link #MAX_COST}.
     *
     * @throws IndexOutOfBoundsException outside the grid
     * @throws IllegalArgumentException   if the cost is not 1-255
     */
    public void setCost(int cellX, int cellZ, int cost) {
        if (cost < 1 || cost > MAX_COST) {
            throw new IllegalArgumentException("cost must be 1-" + MAX_COST + " (was " + cost + ")");
        }
        int i = index(cellX, cellZ);
        byte b = (byte) (cost - 1);
        if (this.cost[i] != b) {
            this.cost[i] = b;
            highestCost = Math.max(highestCost, cost);
            version++;
        }
    }

    /** Makes every cell walkable (or blocked) with cost 1 and without obstacles; heights stay. */
    public void fill(boolean walkable) {
        java.util.Arrays.fill(shut, walkable ? 0 : MARKED);
        java.util.Arrays.fill(cost, (byte) 0);
        highestCost = 1;
        version++;
    }

    /** Bumped by every change; equal versions mean an unchanged grid. */
    public int version() {
        return version;
    }

    /** Turns on heights for this grid, {@link Float#NaN} (none) at first; does nothing when they are on. */
    public void enableHeights() {
        if (heights == null) {
            heights = new float[width * depth];
            java.util.Arrays.fill(heights, Float.NaN);
            version++;
        }
    }

    /** The cell's height in metres; {@link Float#NaN} where there is none, outside the grid and without heights. */
    public float height(int cellX, int cellZ) {
        return heights != null && inside(cellX, cellZ) ? heights[cellZ * width + cellX] : Float.NaN;
    }

    /**
     * Sets the height of the ground at the cell's centre, {@link Float#NaN} for none: no link goes there.
     *
     * @throws IllegalStateException without {@link #enableHeights()}
     * @throws IndexOutOfBoundsException outside the grid
     */
    public void setHeight(int cellX, int cellZ, float metres) {
        if (heights == null) {
            throw new IllegalStateException("call enableHeights() before setHeight");
        }
        int i = index(cellX, cellZ);
        if (Float.compare(heights[i], metres) != 0) {
            heights[i] = metres;
            version++;
        }
    }

    /**
     * Opens the cells from (x0, z0) to (x1, z1), both included, that have a height and blocks those without, as well as
     * those in the middle of a cliff wider than a cell: its parts are each low enough to drop down, the whole is not.
     * Cells beside an edge higher than {@link NavAgent#maxDrop} get the cost {@link NavAgent#edgeCost}, others 1. Cells
     * beyond the grid's edge are left out.
     */
    public void openByHeights(NavAgent agent, int x0, int z0, int x1, int z1) {
        agent.check();
        float straight = Links.walk(agent, cellSize);
        float diagonal = Links.walk(agent, cellSize * 1.41421356f);
        for (int z = Math.max(0, z0); z <= Math.min(depth - 1, z1); z++) {
            for (int x = Math.max(0, x0); x <= Math.min(width - 1, x1); x++) {
                float h = height(x, z);
                setWalkable(x, z, !Float.isNaN(h) && !onCliff(x, z, h, 1, 0, straight)
                        && !onCliff(x, z, h, 0, 1, straight) && !onCliff(x, z, h, 1, 1, diagonal)
                        && !onCliff(x, z, h, 1, -1, diagonal));
                float deep = h - agent.maxDrop - 0.001f;
                setCost(x, z, height(x - 1, z) < deep || height(x + 1, z) < deep || height(x, z - 1) < deep
                        || height(x, z + 1) < deep ? agent.edgeCost : 1);   // false for NaN
            }
        }
    }

    /** Whether the ground goes on rising, or falling, steeper than can be walked on both sides of a cell. */
    private boolean onCliff(int x, int z, float h, int dx, int dz, float walk) {
        float in = h - height(x - dx, z - dz);
        float out = height(x + dx, z + dz) - h;
        return in > walk && out > walk || in < -walk && out < -walk;
    }

    /**
     * How {@code agent} gets from a cell to its neighbour in one of 8 directions: 0 to 3 are +X, -X, +Z and -Z, 4 to 7
     * the diagonals +X+Z, -X+Z, +X-Z and -X-Z, which are only ever walked. Without heights, {@link LinkKind#WALK} where
     * it can be walked.
     *
     * @throws IllegalArgumentException if a value of the agent is out of range
     */
    public LinkKind link(int cellX, int cellZ, int direction, NavAgent agent) {
        if (direction < 0 || direction > 7) {
            throw new IllegalArgumentException("direction must be 0-7 (was " + direction + ")");
        }
        links.use(java.util.Objects.requireNonNull(agent, "agent"));
        return isWalkable(cellX, cellZ) ? KINDS[links.kind(cellX, cellZ, direction, false)] : LinkKind.NONE;
    }

    /**
     * Blocks the cells whose centre is within {@code radius} metres of (x, z), on top of how they are marked; take the
     * agents' radius in. Remove it with the same numbers.
     */
    public void addObstacle(float x, float z, float radius) {
        obstacle(x, z, radius, 1);
    }

    /** Takes an obstacle added with the same numbers away again. */
    public void removeObstacle(float x, float z, float radius) {
        obstacle(x, z, radius, -1);
    }

    private void obstacle(float x, float z, float radius, int change) {
        for (int cz = Math.max(0, cellZ(z - radius)); cz <= Math.min(depth - 1, cellZ(z + radius)); cz++) {
            for (int cx = Math.max(0, cellX(x - radius)); cx <= Math.min(width - 1, cellX(x + radius)); cx++) {
                float dx = centerX(cx) - x;
                float dz = centerZ(cz) - z;
                if (dx * dx + dz * dz > radius * radius) {
                    continue;
                }
                int i = cz * width + cx;
                int count = Math.max(0, Math.min(MOST_OBSTACLES, (shut[i] & MOST_OBSTACLES) + change));
                shut[i] = (byte) (shut[i] & MARKED | count);
                version++;
            }
        }
    }

    /**
     * Moves the grid over the world by whole cells. Cells still inside keep how they are marked, their cost and their
     * height; new ones are blocked, with cost 1 and no height. Obstacles are gone from every cell: add them again
     * ({@link NavObstacles} does).
     */
    public void moveBy(int cellsX, int cellsZ) {
        if (cellsX == 0 && cellsZ == 0) {
            return;
        }
        originX += cellsX * cellSize;
        originZ += cellsZ * cellSize;
        movedX += cellsX;
        movedZ += cellsZ;
        version++;
        int keep = Math.max(0, width - Math.abs(cellsX));
        int to = Math.max(0, -cellsX);
        int from = Math.max(0, cellsX);
        for (int k = 0; k < depth; k++) {
            int z = cellsZ > 0 ? k : depth - 1 - k;   // rows not yet moved are read last
            int row = z * width;
            int old = z + cellsZ;
            boolean kept = old >= 0 && old < depth && keep > 0;
            if (kept) {
                System.arraycopy(shut, old * width + from, shut, row + to, keep);
                System.arraycopy(cost, old * width + from, cost, row + to, keep);
                if (heights != null) {
                    System.arraycopy(heights, old * width + from, heights, row + to, keep);
                }
            }
            for (int x = 0; x < width; x++) {
                if (kept && x >= to && x < to + keep) {
                    shut[row + x] &= MARKED;
                } else {
                    shut[row + x] = MARKED;
                    cost[row + x] = 0;
                    if (heights != null) {
                        heights[row + x] = Float.NaN;
                    }
                }
            }
        }
    }

    private int index(int cellX, int cellZ) {
        if (!inside(cellX, cellZ)) {
            throw new IndexOutOfBoundsException("cell (" + cellX + ", " + cellZ + ") is outside the " + width + " x "
                    + depth + " grid");
        }
        return cellZ * width + cellX;
    }

    // ---- package access for the searches (cell index c = z * width + x)

    boolean open(int c) {
        return shut[c] == 0;
    }

    int costAt(int c) {
        return (cost[c] & 0xff) + 1;
    }

    /** No cell costs more than this. */
    int highestCost() {
        return highestCost;
    }

    /** Null without heights. */
    float[] heights() {
        return heights;
    }

    /** Cells the grid was moved by in all along X; a cell's column plus this is the same place for ever. */
    int movedX() {
        return movedX;
    }

    /** As {@link #movedX}, along Z. */
    int movedZ() {
        return movedZ;
    }
}
