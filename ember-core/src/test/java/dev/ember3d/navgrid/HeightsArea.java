package dev.ember3d.navgrid;

/**
 * The area of the heights prototype (F3-075) as a grid of 80 x 80 cells of 0.5 m: a floor, a terrace of 2 m with two
 * ramps, a pit 4 m deep with a ramp, a block of 1.8 m beside a ledge of 3.5 m, a step of 1 m, and a shelf of 1.2 m that
 * no ramp leads to.
 */
final class HeightsArea {

    private HeightsArea() {
    }

    static float height(float x, float z) {
        if (in(x, z, 4, 18, 4, 18)) {
            return 2f;
        }
        if (in(x, z, 8, 11, -2, 4)) {
            return (z + 2f) / 3f;
        }
        if (in(x, z, -2, 4, 12, 15)) {
            return (x + 2f) / 3f;
        }
        if (in(x, z, -20, 0, 4.5f, 11.5f)) {
            return Math.max(-4f, x * 0.4f);
        }
        if (in(x, z, -16, -10, -16, -10)) {
            return 3.5f;
        }
        if (in(x, z, -9.6f, -7.8f, -14, -12.2f)) {
            return 1.8f;
        }
        if (in(x, z, 12, 18, -10, -6)) {
            return 1f;
        }
        return in(x, z, 2, 6, -18, -14) ? 1.2f : 0f;
    }

    private static boolean in(float x, float z, float x0, float x1, float z0, float z1) {
        return x >= x0 && x < x1 && z >= z0 && z < z1;
    }

    static NavGrid grid(NavAgent agent) {
        NavGrid grid = new NavGrid(80, 80, 0.5f, -20f, -20f);
        grid.enableHeights();
        for (int z = 0; z < 80; z++) {
            for (int x = 0; x < 80; x++) {
                grid.setHeight(x, z, height(grid.centerX(x), grid.centerZ(z)));
            }
        }
        grid.openByHeights(agent, 0, 0, 79, 79);
        return grid;
    }

    static NavAgent agent(float jump) {
        NavAgent a = new NavAgent();
        a.jumpHeight = jump;
        return a;
    }
}
