package dev.ember3d.navgrid;

/**
 * The eight neighbours of a cell in a fixed order (straight ones first), their step costs (10 straight, 14 diagonal,
 * times the entered cell's cost) and the corner rule shared by {@link PathFinder} and {@link FlowField} (F3-025).
 */
final class Neighbours {

    static final int[] DX = {1, -1, 0, 0, 1, -1, 1, -1};
    static final int[] DZ = {0, 0, 1, -1, 1, 1, -1, -1};
    static final int STRAIGHT = 10;
    static final int DIAGONAL = 14;
    static final int UNREACHED = Integer.MAX_VALUE;

    private Neighbours() {
    }

    static int step(int i) {
        return i < 4 ? STRAIGHT : DIAGONAL;
    }

    /**
     * Whether a step from (x, z) in direction {@code i} is allowed: the neighbour is inside and walkable, and a
     * diagonal step has both side cells walkable (no corner cutting).
     */
    static boolean allowed(NavGrid grid, int x, int z, int i) {
        int nx = x + DX[i];
        int nz = z + DZ[i];
        if (!grid.isWalkable(nx, nz)) {
            return false;
        }
        return i < 4 || grid.isWalkable(nx, z) && grid.isWalkable(x, nz);
    }

    /** Octile distance in step units between two cells (the A* heuristic; admissible as costs are at least 1). */
    static int octile(int x0, int z0, int x1, int z1) {
        int dx = Math.abs(x1 - x0);
        int dz = Math.abs(z1 - z0);
        return STRAIGHT * Math.max(dx, dz) + (DIAGONAL - STRAIGHT) * Math.min(dx, dz);
    }
}
