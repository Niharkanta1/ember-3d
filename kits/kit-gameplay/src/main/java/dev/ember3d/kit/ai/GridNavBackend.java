package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.IntSet;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.navgrid.LinkKind;
import dev.ember3d.navgrid.NavAgent;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.navgrid.NavPath;
import dev.ember3d.navgrid.PathFinder;
import java.util.Objects;

/**
 * Ways for {@link Walker}s on a {@link NavGrid}, with or without heights (F3-100). A kind is a {@link NavAgent}. On a
 * grid without heights points lie at height 0.
 *
 * <p>There are no partial ways on a grid: a goal that cannot be reached has none. One on a blocked cell is moved to the
 * nearest open cell within 2 m.
 */
@PublicApi
public final class GridNavBackend implements NavBackend {

    private static final Log LOG = Log.get("ai");
    /** How far a point may be from a cell one can walk on, metres. */
    private static final float NEAR = 2f;
    private static final int TRIES = 16;

    private final PathFinder finder;
    private final NavGrid grid;
    private final IntMap<NavAgent> agents = new IntMap<>();
    private final IntSet warned = new IntSet();
    private final NavPath path = new NavPath();
    private final Vector3 goal = new Vector3();

    /** Shares the finder with others of the same thread. Kind 0 is a new {@link NavAgent}. */
    public GridNavBackend(PathFinder finder) {
        this.finder = Objects.requireNonNull(finder, "finder");
        grid = finder.grid();
        agents.put(0, new NavAgent());
    }

    /** What walkers of a kind can do. */
    public void setAgent(int kind, NavAgent agent) {
        agents.put(kind, Objects.requireNonNull(agent, "agent"));
    }

    private NavAgent agent(int kind) {
        NavAgent agent = agents.get(kind);
        if (agent == null) {
            if (warned.add(kind)) {
                LOG.warn("There is no agent for walkers of kind " + kind + "; they go as kind 0 (call setAgent)");
            }
            agent = agents.get(0);
        }
        return agent;
    }

    @Override
    public boolean findWay(Vector3 from, Vector3 to, int kind, Way out) {
        out.clear();
        if (!nearestWalkable(to, kind, goal) || !finder.find(agent(kind), from.x, from.z, goal.x, goal.z, path)) {
            return false;
        }
        for (int i = 0; i < path.size(); i++) {
            LinkKind link = path.link(i);
            if (!out.add(path.x(i), path.y(i), path.z(i), link == LinkKind.JUMP ? WayKind.JUMP
                    : link == LinkKind.DROP ? WayKind.DROP : WayKind.WALK, -1)) {
                break;
            }
        }
        return true;
    }

    @Override
    public boolean nearestWalkable(Vector3 point, int kind, Vector3 out) {
        int cx = grid.cellX(point.x);
        int cz = grid.cellZ(point.z);
        if (grid.isWalkable(cx, cz)) {
            out.set(point.x, height(cx, cz), point.z);
            return true;
        }
        int reach = MathUtils.ceil(NEAR / grid.cellSize());
        float best = NEAR * NEAR;
        int bestX = 0;
        int bestZ = -1;
        for (int z = Math.max(0, cz - reach); z <= Math.min(grid.depth() - 1, cz + reach); z++) {
            for (int x = Math.max(0, cx - reach); x <= Math.min(grid.width() - 1, cx + reach); x++) {
                float dx = grid.centerX(x) - point.x;
                float dz = grid.centerZ(z) - point.z;
                if (dx * dx + dz * dz <= best && grid.isWalkable(x, z)) {
                    best = dx * dx + dz * dz;
                    bestX = x;
                    bestZ = z;
                }
            }
        }
        if (bestZ < 0) {
            return false;
        }
        out.set(grid.centerX(bestX), height(bestX, bestZ), grid.centerZ(bestZ));
        return true;
    }

    private float height(int x, int z) {
        float h = grid.height(x, z);
        return Float.isNaN(h) ? 0f : h;
    }

    /** {@inheritDoc} Over cells of cost 1 only, as paths are smoothed; the cell it starts in may cost more. */
    @Override
    public boolean walkableStraight(Vector3 from, Vector3 to, int kind) {
        NavAgent agent = agent(kind);
        int x = grid.cellX(from.x);
        int z = grid.cellZ(from.z);
        int endX = grid.cellX(to.x);
        int endZ = grid.cellZ(to.z);
        if (!grid.isWalkable(x, z)) {
            return false;
        }
        float size = grid.cellSize();
        float dx = Math.abs(to.x - from.x);
        float dz = Math.abs(to.z - from.z);
        int stepX = endX > x ? 1 : -1;
        int stepZ = endZ > z ? 1 : -1;
        // How far along the line, from 0 to 1, the next border of each kind is.
        float nextX = dx > 0f ? (size / 2f + stepX * (grid.centerX(x) - from.x)) / dx : Float.MAX_VALUE;
        float nextZ = dz > 0f ? (size / 2f + stepZ * (grid.centerZ(z) - from.z)) / dz : Float.MAX_VALUE;
        while (x != endX || z != endZ) {
            boolean alongX = z == endZ || x != endX && nextX <= nextZ;
            if (grid.link(x, z, alongX ? stepX > 0 ? 0 : 1 : stepZ > 0 ? 2 : 3, agent) != LinkKind.WALK) {
                return false;
            }
            if (alongX) {
                x += stepX;
                nextX += size / dx;
            } else {
                z += stepZ;
                nextZ += size / dz;
            }
            if (grid.cost(x, z) != 1) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean randomWalkable(Vector3 around, float radius, int kind, RandomXS128 random, Vector3 out) {
        float aroundX = around.x;
        float aroundZ = around.z;
        for (int i = 0; i < TRIES; i++) {
            float r = radius * (float) Math.sqrt(random.nextFloat());
            float angle = random.nextFloat() * MathUtils.PI2;
            float x = aroundX + r * MathUtils.cos(angle);
            float z = aroundZ + r * MathUtils.sin(angle);
            int cx = grid.cellX(x);
            int cz = grid.cellZ(z);
            if (grid.isWalkable(cx, cz)) {
                out.set(x, height(cx, cz), z);
                return true;
            }
        }
        return false;
    }

    @Override
    public int version() {
        return grid.version();
    }
}
