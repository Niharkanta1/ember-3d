package dev.ember3d.navgrid;

/**
 * The eight neighbours of a cell in a fixed order (straight ones first), their step costs (10 straight, 14 diagonal,
 * times the entered cell's cost), shared by {@link PathFinder} and {@link FlowField} (F3-025); {@link Links} has the
 * corner rule.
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

    /** Octile distance in step units between two cells (the A* heuristic; admissible as costs are at least 1). */
    static int octile(int x0, int z0, int x1, int z1) {
        int dx = Math.abs(x1 - x0);
        int dz = Math.abs(z1 - z0);
        return STRAIGHT * Math.max(dx, dz) + (DIAGONAL - STRAIGHT) * Math.min(dx, dz);
    }
}
