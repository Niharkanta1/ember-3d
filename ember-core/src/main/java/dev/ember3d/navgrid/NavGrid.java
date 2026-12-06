package dev.ember3d.navgrid;

import dev.ember3d.core.PublicApi;

/**
 * A grid of square cells on the XZ plane (F3-025): each cell is walkable or blocked and has a cost from 1 (open
 * ground) to 255 (avoid if possible). Cell (0, 0) has its corner at ({@link #originX()}, {@link #originZ()}); cell
 * (x, z) covers {@code originX + x * cellSize} to {@code originX + (x + 1) * cellSize} on X, and likewise on Z.
 * Cells outside the grid read as blocked. Every change bumps {@link #version()}, which {@link FlowField} watches.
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

    private final int width;
    private final int depth;
    private final float cellSize;
    private final float originX;
    private final float originZ;
    private final boolean[] walkable;
    private final byte[] cost;
    private int version;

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
        walkable = new boolean[width * depth];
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
        return inside(cellX, cellZ) && walkable[cellZ * width + cellX];
    }

    /** @throws IndexOutOfBoundsException outside the grid */
    public void setWalkable(int cellX, int cellZ, boolean walkable) {
        int i = index(cellX, cellZ);
        if (this.walkable[i] != walkable) {
            this.walkable[i] = walkable;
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
            version++;
        }
    }

    /** Makes every cell walkable (or blocked) with cost 1. */
    public void fill(boolean walkable) {
        java.util.Arrays.fill(this.walkable, walkable);
        java.util.Arrays.fill(cost, (byte) 0);
        version++;
    }

    /** Bumped by every change; equal versions mean an unchanged grid. */
    public int version() {
        return version;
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
        return walkable[c];
    }

    int costAt(int c) {
        return (cost[c] & 0xff) + 1;
    }
}
