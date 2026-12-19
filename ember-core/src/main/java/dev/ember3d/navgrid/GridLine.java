package dev.ember3d.navgrid;

/**
 * Whether a straight line on XZ crosses only walkable cells of cost 1 (F3-025, path smoothing): a cell walk
 * (Amanatides and Woo); where the line passes exactly through a corner, both side cells must be clear too. Over
 * heights (F3-086) every border it crosses must be walked.
 */
final class GridLine {

    private GridLine() {
    }

    static boolean clear(NavGrid grid, float x0, float z0, float x1, float z1) {
        return clear(grid, new Links(grid), x0, z0, x1, z1);
    }

    static boolean clear(NavGrid grid, Links links, float x0, float z0, float x1, float z1) {
        float size = grid.cellSize();
        float fx = (x0 - grid.originX()) / size;
        float fz = (z0 - grid.originZ()) / size;
        float tx = (x1 - grid.originX()) / size;
        float tz = (z1 - grid.originZ()) / size;
        int x = (int) Math.floor(fx);
        int z = (int) Math.floor(fz);
        int endX = (int) Math.floor(tx);
        int endZ = (int) Math.floor(tz);
        float dx = tx - fx;
        float dz = tz - fz;
        int stepX = dx > 0 ? 1 : dx < 0 ? -1 : 0;
        int stepZ = dz > 0 ? 1 : dz < 0 ? -1 : 0;
        float tDeltaX = stepX == 0 ? Float.POSITIVE_INFINITY : Math.abs(1f / dx);
        float tDeltaZ = stepZ == 0 ? Float.POSITIVE_INFINITY : Math.abs(1f / dz);
        float tMaxX = stepX == 0 ? Float.POSITIVE_INFINITY
                : (stepX > 0 ? (x + 1 - fx) : (fx - x)) * tDeltaX;
        float tMaxZ = stepZ == 0 ? Float.POSITIVE_INFINITY
                : (stepZ > 0 ? (z + 1 - fz) : (fz - z)) * tDeltaZ;
        int guard = Math.abs(endX - x) + Math.abs(endZ - z) + 2;
        while (true) {
            if (!open(grid, x, z)) {
                return false;
            }
            if (x == endX && z == endZ || guard-- <= 0) {
                return true;
            }
            if (Math.abs(tMaxX - tMaxZ) < 1e-6f) {
                // through a corner: both side cells must be clear
                if (!open(grid, x + stepX, z) || !open(grid, x, z + stepZ)) {
                    return false;
                }
                if (!links.flat() && (!walks(links, x, z, stepX, 0) || !walks(links, x, z, 0, stepZ)
                        || !walks(links, x + stepX, z, 0, stepZ) || !walks(links, x, z + stepZ, stepX, 0))) {
                    return false;
                }
                x += stepX;
                z += stepZ;
                tMaxX += tDeltaX;
                tMaxZ += tDeltaZ;
                guard--;
            } else if (tMaxX < tMaxZ) {
                if (!links.flat() && !walks(links, x, z, stepX, 0)) {
                    return false;
                }
                x += stepX;
                tMaxX += tDeltaX;
            } else {
                if (!links.flat() && !walks(links, x, z, 0, stepZ)) {
                    return false;
                }
                z += stepZ;
                tMaxZ += tDeltaZ;
            }
        }
    }

    /** Whether the step along one axis from (x, z) is walked, both ways being the same. */
    private static boolean walks(Links links, int x, int z, int dx, int dz) {
        return links.kind(x, z, dx > 0 ? 0 : dx < 0 ? 1 : dz > 0 ? 2 : 3, false) == Links.WALK;
    }

    private static boolean open(NavGrid grid, int x, int z) {
        return grid.isWalkable(x, z) && grid.cost(x, z) == 1;
    }
}
