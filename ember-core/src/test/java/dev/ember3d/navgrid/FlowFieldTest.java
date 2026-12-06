package dev.ember3d.navgrid;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector2;
import org.junit.jupiter.api.Test;

/** Flow fields (F3-025, criteria 5-7). */
class FlowFieldTest {

    private final NavGrid grid = new NavGrid(12, 10, 0.5f, -3f, -2.5f);
    private final FlowField field = new FlowField(grid);
    private final Vector2 dir = new Vector2();

    @Test
    void distancesMatchAStarPathCosts() {
        maze();
        field.setGoal(grid.centerX(10), grid.centerZ(8));
        field.update();
        PathFinder finder = new PathFinder(grid);
        NavPath path = new NavPath();
        for (int z = 0; z < grid.depth(); z++) {
            for (int x = 0; x < grid.width(); x++) {
                float wx = grid.centerX(x);
                float wz = grid.centerZ(z);
                boolean found = grid.isWalkable(x, z)
                        && finder.find(wx, wz, grid.centerX(10), grid.centerZ(8), path);
                if (!found) {
                    assertThat(field.reachable(wx, wz)).as("cell %d, %d", x, z).isFalse();
                    continue;
                }
                float metres = finder.lastCost(grid.centerX(10), grid.centerZ(8)) * grid.cellSize() / 10f;
                assertThat(field.distance(wx, wz)).as("cell %d, %d", x, z).isCloseTo(metres, within(1e-4f));
            }
        }
    }

    @Test
    void followingTheDirectionsReachesTheGoalFromEveryReachableCell() {
        maze();
        field.setGoal(grid.centerX(10), grid.centerZ(8));
        field.update();
        for (int z = 0; z < grid.depth(); z++) {
            for (int x = 0; x < grid.width(); x++) {
                float wx = grid.centerX(x);
                float wz = grid.centerZ(z);
                if (!field.reachable(wx, wz)) {
                    continue;
                }
                int steps = 0;
                while (!field.isGoal(wx, wz)) {
                    float before = field.distance(wx, wz);
                    assertThat(field.direction(wx, wz, dir)).isTrue();
                    assertThat(dir.len()).isCloseTo(1f, within(1e-5f));
                    int nx = grid.cellX(wx) + Math.round(Math.signum(dir.x));
                    int nz = grid.cellZ(wz) + Math.round(Math.signum(dir.y));
                    assertThat(grid.isWalkable(nx, nz)).isTrue();
                    wx = grid.centerX(nx);
                    wz = grid.centerZ(nz);
                    assertThat(field.distance(wx, wz)).isLessThan(before);
                    assertThat(++steps).isLessThan(200);
                }
                assertThat(field.direction(wx, wz, dir)).isTrue();
                assertThat(dir.isZero()).isTrue();
            }
        }
    }

    @Test
    void unreachableBlockedAndOutsideCellsGiveFalse() {
        for (int z = 0; z < grid.depth(); z++) {
            grid.setWalkable(6, z, false);
        }
        field.setGoal(grid.centerX(9), grid.centerZ(5));
        field.update();
        assertThat(field.direction(grid.centerX(2), grid.centerZ(2), dir)).isFalse();
        assertThat(dir.isZero()).isTrue();
        assertThat(field.distance(grid.centerX(2), grid.centerZ(2))).isEqualTo(Float.POSITIVE_INFINITY);
        assertThat(field.direction(grid.centerX(6), grid.centerZ(2), dir)).as("blocked").isFalse();
        assertThat(field.direction(-10f, 0f, dir)).as("outside").isFalse();
        assertThat(field.direction(grid.centerX(8), grid.centerZ(5), dir)).isTrue();
        assertThat(dir.x).isEqualTo(1f);
        // a goal outside the grid reaches nothing
        field.setGoal(100f, 100f);
        field.update();
        assertThat(field.reachable(grid.centerX(8), grid.centerZ(5))).isFalse();
    }

    @Test
    void aBlockedGoalCellIsReplacedByTheNearestOpenCells() {
        // a 2 x 2 block at cells (5..6, 4..5); the goal stands in its corner cell (6, 5), as a target touching cover
        for (int z = 4; z <= 5; z++) {
            for (int x = 5; x <= 6; x++) {
                grid.setWalkable(x, z, false);
            }
        }
        field.setGoal(grid.centerX(6), grid.centerZ(5));
        field.update();

        assertThat(field.isGoal(grid.centerX(6), grid.centerZ(5))).isTrue();
        for (int[] c : new int[][] {{7, 5}, {7, 6}, {6, 6}, {5, 6}, {7, 4}}) {   // the open ring around the goal
            assertThat(field.distance(grid.centerX(c[0]), grid.centerZ(c[1]))).as("cell %d, %d", c[0], c[1])
                    .isZero();
        }
        assertThat(field.distance(grid.centerX(4), grid.centerZ(4))).as("one ring farther").isPositive();
        // every open cell has a way, and following it ends next to the goal
        for (int z = 0; z < grid.depth(); z++) {
            for (int x = 0; x < grid.width(); x++) {
                if (grid.isWalkable(x, z)) {
                    assertThat(field.reachable(grid.centerX(x), grid.centerZ(z))).as("cell %d, %d", x, z).isTrue();
                }
            }
        }
        assertThat(field.direction(grid.centerX(1), grid.centerZ(5), dir)).isTrue();
        assertThat(dir.x).isPositive();
    }

    @Test
    void aGoalDeepInsideABlockReachesNothing() {
        grid.fill(false);
        grid.setWalkable(0, 0, true);
        grid.setWalkable(1, 0, true);
        field.setGoal(grid.centerX(11), grid.centerZ(9));   // 9 cells from the open corner
        field.update();
        assertThat(field.reachable(grid.centerX(0), grid.centerZ(0))).isFalse();

        field.setGoal(grid.centerX(4), grid.centerZ(3));   // 3 cells away: the corner stands in for it
        field.update();
        assertThat(field.reachable(grid.centerX(0), grid.centerZ(0))).isTrue();
        assertThat(field.distance(grid.centerX(1), grid.centerZ(0))).isZero();
        assertThat(field.distance(grid.centerX(0), grid.centerZ(0))).isPositive();
    }

    @Test
    void updateRebuildsOnlyWhenTheGoalCellOrTheGridChanged() {
        field.setGoal(0.1f, 0.1f);
        assertThat(field.update()).isTrue();
        assertThat(field.update()).isFalse();
        field.setGoal(0.2f, 0.2f);   // the same cell
        assertThat(field.update()).isFalse();
        field.setGoal(0.6f, 0.2f);   // the next cell
        assertThat(field.update()).isTrue();
        grid.setWalkable(0, 0, true);   // no change
        assertThat(field.update()).isFalse();
        grid.setCost(0, 0, 3);
        assertThat(field.update()).isTrue();
        assertThat(field.rebuilds()).isEqualTo(3);
    }

    @Test
    void costsBendTheFieldAroundExpensiveCells() {
        for (int z = 0; z < 9; z++) {
            grid.setCost(6, z, 255);
        }
        field.setGoal(grid.centerX(8), grid.centerZ(2));
        field.update();
        // from (4, 2) the cheap way goes up to z = 9 and around
        float far = field.distance(grid.centerX(4), grid.centerZ(2));
        assertThat(far).isLessThan(255 * 0.5f);
        assertThat(field.direction(grid.centerX(4), grid.centerZ(2), dir)).isTrue();
        assertThat(dir.y).isGreaterThan(0f);
    }

    /** Walls with gaps, so every cell is reachable the long way round, and one closed pocket. */
    private void maze() {
        for (int z = 0; z < 8; z++) {
            grid.setWalkable(3, z, false);
        }
        for (int z = 2; z < 10; z++) {
            grid.setWalkable(7, z, false);
        }
        grid.setCost(5, 5, 4);
        // a closed pocket at (0..1, 8..9)
        grid.setWalkable(2, 8, false);
        grid.setWalkable(2, 9, false);
        grid.setWalkable(0, 7, false);
        grid.setWalkable(1, 7, false);
        grid.setWalkable(2, 7, false);
    }
}
