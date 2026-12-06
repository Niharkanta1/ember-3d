package dev.ember3d.navgrid;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.Mover;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import java.util.Objects;

/**
 * Marks a {@link NavGrid}'s cells from planar colliders (F3-025): a cell is blocked when a circle of
 * {@link #agentRadius} at its centre, at {@link #height}, overlaps a collider that is not a trigger, not a
 * {@link Mover}, and whose layer is in {@link #mask}. The grid is thereby grown by the agent's radius. Build after a
 * {@link Collision#step()}, so new colliders are indexed. Cells are tested at their centre only: keep the cell size at
 * most the agent's diameter, and the agent's radius at least half the thinnest wall. Costs are left as they are.
 */
@PublicApi
public final class NavGridBuilder {

    private final Collision collision;
    private final World world;
    private final IntArray found = new IntArray();
    private float agentRadius = 0.4f;
    private float height = 0.5f;
    private int mask = ~0;

    public NavGridBuilder(Collision collision, World world) {
        this.collision = Objects.requireNonNull(collision, "collision");
        this.world = Objects.requireNonNull(world, "world");
    }

    /**
     * The radius of the agents the grid is for, in metres (default 0.4).
     *
     * @throws IllegalArgumentException if negative
     */
    public NavGridBuilder agentRadius(float metres) {
        if (!(metres >= 0f)) {
            throw new IllegalArgumentException("agent radius must be >= 0 (was " + metres + ")");
        }
        agentRadius = metres;
        return this;
    }

    /** The height above the floor at which colliders block, in metres (default 0.5). */
    public NavGridBuilder height(float y) {
        height = y;
        return this;
    }

    /** The collider layers that block (default all). */
    public NavGridBuilder mask(int layers) {
        mask = layers;
        return this;
    }

    public float agentRadius() {
        return agentRadius;
    }

    public float height() {
        return height;
    }

    public int mask() {
        return mask;
    }

    /** Marks every cell of the grid walkable or blocked. */
    public void build(NavGrid grid) {
        mark(grid, 0, 0, grid.width() - 1, grid.depth() - 1);
    }

    /** Marks the cells whose centre lies in the rectangle (world metres), for example where a door opened. */
    public void build(NavGrid grid, float minX, float minZ, float maxX, float maxZ) {
        float half = grid.cellSize() * 0.5f;
        int x0 = Math.max(0, (int) Math.ceil((minX - grid.originX()) / grid.cellSize() - 0.5f));
        int z0 = Math.max(0, (int) Math.ceil((minZ - grid.originZ()) / grid.cellSize() - 0.5f));
        int x1 = Math.min(grid.width() - 1, (int) Math.floor((maxX - grid.originX() - half) / grid.cellSize()));
        int z1 = Math.min(grid.depth() - 1, (int) Math.floor((maxZ - grid.originZ() - half) / grid.cellSize()));
        mark(grid, x0, z0, x1, z1);
    }

    private void mark(NavGrid grid, int x0, int z0, int x1, int z1) {
        for (int z = z0; z <= z1; z++) {
            float cz = grid.centerZ(z);
            for (int x = x0; x <= x1; x++) {
                grid.setWalkable(x, z, !blocked(grid.centerX(x), cz));
            }
        }
    }

    private boolean blocked(float x, float z) {
        collision.overlapCircle(x, z, agentRadius, height, mask, found);
        for (int i = 0; i < found.size; i++) {
            int e = found.get(i);
            if (world.has(e, Mover.class)) {
                continue;
            }
            Collider c = world.get(e, Collider.class);
            if (c != null && !c.trigger) {
                return true;
            }
        }
        return false;
    }
}
