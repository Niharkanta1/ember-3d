package dev.ember3d.navgrid;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** A* paths (F3-025, criteria 3-5). */
class PathFinderTest {

    /** 10 x 10 cells of 1 m from (0, 0). */
    private final NavGrid grid = new NavGrid(10, 10, 1f, 0f, 0f);
    private final PathFinder finder = new PathFinder(grid);
    private final NavPath path = new NavPath();

    @Test
    void onOpenGroundTheSmoothedPathIsStraight() {
        assertThat(finder.find(0.5f, 0.5f, 8.5f, 3.5f, path)).isTrue();
        assertThat(path.size()).isEqualTo(2);
        assertThat(path.x(0)).isEqualTo(0.5f);
        assertThat(path.z(1)).isEqualTo(3.5f);
        // the octile cost: 5 straight + 3 diagonal steps
        assertThat(finder.lastCost(8.5f, 3.5f)).isEqualTo(5 * 10 + 3 * 14);
    }

    @Test
    void withoutSmoothingThereIsOnePointPerCell() {
        finder.setSmoothing(false);
        assertThat(finder.find(0.5f, 0.5f, 5.2f, 0.7f, path)).isTrue();
        assertThat(path.size()).isEqualTo(6);   // start, 4 cells between, goal
        assertThat(path.x(5)).isEqualTo(5.2f);
        assertThat(path.z(5)).isEqualTo(0.7f);
        for (int i = 1; i < 5; i++) {
            assertThat(path.x(i)).isEqualTo(i + 0.5f);
            assertThat(path.z(i)).isEqualTo(0.5f);
        }
    }

    @Test
    void goesAroundAWallWithoutCuttingCorners() {
        wall(5, 0, 8);   // x = 5, z = 0..8: the gap is at z = 9
        finder.setSmoothing(false);
        assertThat(finder.find(2.5f, 2.5f, 8.5f, 2.5f, path)).isTrue();
        for (int i = 0; i < path.size(); i++) {
            assertThat(grid.isWalkable(grid.cellX(path.x(i)), grid.cellZ(path.z(i)))).isTrue();
        }
        for (int i = 1; i < path.size(); i++) {
            int x0 = grid.cellX(path.x(i - 1));
            int z0 = grid.cellZ(path.z(i - 1));
            int x1 = grid.cellX(path.x(i));
            int z1 = grid.cellZ(path.z(i));
            assertThat(Math.abs(x1 - x0)).isLessThanOrEqualTo(1);
            assertThat(Math.abs(z1 - z0)).isLessThanOrEqualTo(1);
            if (x0 != x1 && z0 != z1) {
                assertThat(grid.isWalkable(x1, z0) && grid.isWalkable(x0, z1)).as("corner at step %d", i).isTrue();
            }
        }
        // through the gap at (5, 9): the only way
        boolean gap = false;
        for (int i = 0; i < path.size(); i++) {
            gap |= grid.cellX(path.x(i)) == 5 && grid.cellZ(path.z(i)) == 9;
        }
        assertThat(gap).isTrue();
        // smoothed, it keeps few points, and every leg stays clear
        finder.setSmoothing(true);
        assertThat(finder.find(2.5f, 2.5f, 8.5f, 2.5f, path)).isTrue();
        assertThat(path.size()).isBetween(3, 5);
        for (int i = 1; i < path.size(); i++) {
            assertThat(GridLine.clear(grid, path.x(i - 1), path.z(i - 1), path.x(i), path.z(i))).isTrue();
        }
    }

    @Test
    void noWayGivesFalseAndAnEmptyPath() {
        wall(5, 0, 9);
        assertThat(finder.find(2.5f, 2.5f, 8.5f, 2.5f, path)).isFalse();
        assertThat(path.size()).isZero();
        assertThat(finder.find(2.5f, 2.5f, 5.5f, 2.5f, path)).as("blocked goal").isFalse();
        assertThat(finder.find(-1f, 2.5f, 1.5f, 2.5f, path)).as("start outside").isFalse();
        assertThat(finder.find(1.5f, 2.5f, 11f, 2.5f, path)).as("goal outside").isFalse();
    }

    @Test
    void aStartInsideABlockedCellStillFindsTheWayOut() {
        grid.setWalkable(2, 2, false);
        assertThat(finder.find(2.5f, 2.5f, 7.5f, 2.5f, path)).isTrue();
        assertThat(path.x(path.size() - 1)).isEqualTo(7.5f);
    }

    @Test
    void costsMakeTheSearchGoAroundExpensiveCells() {
        // a band of cost-9 cells across x = 5, except at z = 9
        for (int z = 0; z < 9; z++) {
            grid.setCost(5, z, 9);
        }
        finder.setSmoothing(false);
        assertThat(finder.find(4.5f, 1.5f, 6.5f, 1.5f, path)).isTrue();
        // straight through costs 9 * 10 + 10 = 100; around is longer but cheaper? No: around is about 16 steps
        assertThat(finder.lastCost(6.5f, 1.5f)).isEqualTo(9 * 10 + 10);
        // with cost 255 the detour is cheaper
        for (int z = 0; z < 9; z++) {
            grid.setCost(5, z, 255);
        }
        assertThat(finder.find(4.5f, 1.5f, 6.5f, 1.5f, path)).isTrue();
        assertThat(finder.lastCost(6.5f, 1.5f)).isLessThan(255 * 10);
        boolean through = false;
        for (int i = 1; i < path.size() - 1; i++) {
            through |= grid.cellX(path.x(i)) == 5 && grid.cellZ(path.z(i)) < 9;
        }
        assertThat(through).isFalse();
    }

    @Test
    void maxNodesLimitsTheSearch() {
        wall(5, 0, 8);
        finder.setMaxNodes(5);
        assertThat(finder.find(2.5f, 2.5f, 8.5f, 2.5f, path)).isFalse();
        finder.setMaxNodes(100);
        assertThat(finder.find(2.5f, 2.5f, 8.5f, 2.5f, path)).isTrue();
        assertThat(path.length()).isGreaterThan(6f);
    }

    private void wall(int x, int z0, int z1) {
        for (int z = z0; z <= z1; z++) {
            grid.setWalkable(x, z, false);
        }
    }
}
