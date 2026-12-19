package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;
import dev.ember3d.navgrid.NavAgent;
import dev.ember3d.navgrid.NavGrid;
import java.util.Objects;

/**
 * Marks the cells of a {@link NavGrid} from an area of generated ground (F3-086): each gets the ground's height at its
 * centre, and is blocked under water deeper than {@value AreaChecks#MAX_WADE} m and on cliffs wider than a cell. Put the
 * cells' centres on the ground's samples, as {@link GroundNav} does: an edge then lies between two cells, not in one.
 * Props and trunks are not looked at; their entities' {@code NavObstacle} blocks the cells ({@link GroundBuilder}).
 */
@PublicApi
public final class GroundNavBuilder {

    private final NavAgent agent;

    /** @param agent whose step and slope say what a cliff is */
    public GroundNavBuilder(NavAgent agent) {
        this.agent = Objects.requireNonNull(agent, "agent");
    }

    /** Marks the cells of {@code grid} on the area; enables the grid's heights. */
    public void build(AreaGround area, NavGrid grid) {
        float maxX = area.minX() + (area.samplesX() - 1) * GroundRule.SAMPLE_SPACING;
        float maxZ = area.minZ() + (area.samplesZ() - 1) * GroundRule.SAMPLE_SPACING;
        build(area, grid, first(area.minX(), grid.originX(), grid), first(area.minZ(), grid.originZ(), grid),
                first(maxX, grid.originX(), grid), first(maxZ, grid.originZ(), grid));
    }

    /** The first cell along an axis whose centre is at {@code from} metres or beyond. */
    private static int first(float from, float origin, NavGrid grid) {
        return (int) Math.ceil((from - origin) / grid.cellSize() - 0.5f);
    }

    /** Marks the cells from (x0, z0) up to but without (x1, z1) from the area, or as no ground when that is null. */
    void build(AreaGround area, NavGrid grid, int x0, int z0, int x1, int z1) {
        grid.enableHeights();
        int lastX = Math.min(grid.width(), x1);
        int lastZ = Math.min(grid.depth(), z1);
        float deep = area == null ? 0f : area.plan().theme().waterLevel() - AreaChecks.MAX_WADE;
        for (int z = Math.max(0, z0); z < lastZ; z++) {
            for (int x = Math.max(0, x0); x < lastX; x++) {
                float h = area == null ? Float.NaN
                        : area.heightAtLocal(grid.centerX(x) - area.minX(), grid.centerZ(z) - area.minZ());
                grid.setHeight(x, z, h < deep ? Float.NaN : h);
            }
        }
        grid.openByHeights(agent, x0 - 1, z0 - 1, x1, z1);   // an edge's cells on the other side see it too
    }
}
