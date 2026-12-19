package dev.ember3d.navgrid;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** A* over the heights prototype's area (F3-086, criterion 1). */
class PathFinderHeightsTest {

    private final NavAgent walker = HeightsArea.agent(0f);
    private final NavGrid grid = HeightsArea.grid(walker);
    private final PathFinder finder = new PathFinder(grid);
    private final NavPath path = new NavPath();

    private boolean has(LinkKind kind) {
        for (int i = 0; i < path.size(); i++) {
            if (path.link(i) == kind) {
                return true;
            }
        }
        return false;
    }

    /** Walks the path in small steps: the ground changes by no more than a step except along drops and jumps. */
    private void assertWalked() {
        for (int i = 0; i < path.size(); i++) {
            assertThat(path.y(i)).isEqualTo(HeightsArea.height(grid.centerX(grid.cellX(path.x(i))),
                    grid.centerZ(grid.cellZ(path.z(i)))));
            if (i == 0 || path.link(i) != LinkKind.WALK) {
                continue;
            }
            float h = path.y(i - 1);
            for (int k = 1; k <= 400; k++) {
                float x = path.x(i - 1) + (path.x(i) - path.x(i - 1)) * k / 400f;
                float z = path.z(i - 1) + (path.z(i) - path.z(i - 1)) * k / 400f;
                float to = grid.height(grid.cellX(x), grid.cellZ(z));
                assertThat(Math.abs(to - h)).as("at %s, %s", x, z).isLessThanOrEqualTo(0.51f);
                h = to;
            }
        }
    }

    @Test
    void withoutAJumpItTakesTheRampToTheTerrace() {
        assertThat(finder.find(walker, 15f, 0f, 15f, 6f, path)).isTrue();
        assertThat(path.y(path.size() - 1)).isEqualTo(2f);
        assertThat(has(LinkKind.JUMP)).isFalse();
        assertThat(has(LinkKind.DROP)).isFalse();
        assertThat(path.length()).as("round by the ramp at x 8 to 11").isGreaterThan(10f);
        assertWalked();
    }

    @Test
    void aHighTerraceIsLeftByTheRampAndALowOneOverItsEdge() {
        assertThat(finder.find(walker, 15f, 6f, 15f, 2f, path)).isTrue();
        for (int i = 1; i < path.size(); i++) {
            assertThat(path.y(i - 1) - path.y(i)).as("2 m is more than it drops").isLessThan(2f);
        }
        assertThat(path.length()).as("by the ramp").isGreaterThan(8f);
        assertWalked();

        assertThat(finder.find(walker, 15f, -8f, 15f, -4f, path)).isTrue();
        int drop = path.size() - 2;
        assertThat(path.link(drop)).isEqualTo(LinkKind.DROP);
        assertThat(path.y(drop - 1)).isEqualTo(1f);
        assertThat(path.y(drop)).isZero();
        assertThat(Math.hypot(path.x(drop) - path.x(drop - 1), path.z(drop) - path.z(drop - 1))).isEqualTo(0.5);
        assertWalked();
        assertThat(finder.find(walker, 15f, -4f, 15f, -8f, path)).as("not back up").isFalse();
        assertThat(finder.find(HeightsArea.agent(1f), 15f, -4f, 15f, -8f, path)).isTrue();
        assertThat(has(LinkKind.JUMP)).isTrue();
    }

    @Test
    void thePitIsEnteredByItsRampOrByADrop() {
        assertThat(finder.find(walker, -15f, 0f, -15f, 8f, path)).isTrue();
        assertThat(path.y(path.size() - 1)).isEqualTo(-4f);
        assertWalked();
        walker.maxDrop = 4.5f;
        assertThat(finder.find(walker, -15f, 0f, -15f, 8f, path)).isTrue();
        assertThat(has(LinkKind.DROP)).isTrue();
        assertThat(path.length()).isLessThan(9f);
    }

    @Test
    void theHighLedgeIsReachedByNobodyAndTheBlockByAGoodJump() {
        assertThat(finder.find(walker, -5f, -13f, -13f, -13f, path)).isFalse();
        assertThat(finder.find(walker, -5f, -13f, -8.7f, -13f, path)).isFalse();
        NavAgent jumper = HeightsArea.agent(2f);
        assertThat(finder.find(jumper, -5f, -13f, -13f, -13f, path)).isFalse();
        assertThat(finder.find(jumper, -5f, -13f, -8.7f, -13f, path)).isTrue();
        assertThat(path.y(path.size() - 1)).isEqualTo(1.8f);
        assertThat(has(LinkKind.JUMP)).isTrue();
    }

    @Test
    void aDropIsWorthAShortWayRoundOnly() {
        walker.dropCost = 200;
        assertThat(finder.find(walker, 4f, -16f, 4f, -11f, path)).as("the only way").isTrue();
        assertThat(has(LinkKind.DROP)).isTrue();
        walker.maxDrop = 2.1f;
        assertThat(finder.find(walker, 9.5f, 5f, 12f, 3f, path)).isTrue();
        assertThat(has(LinkKind.DROP)).as("the ramp is near").isFalse();
        walker.dropCost = 1;
        assertThat(finder.find(walker, 9.5f, 5f, 12f, 3f, path)).isTrue();
        assertThat(has(LinkKind.DROP)).isTrue();
    }

    @Test
    void withoutSmoothingEveryCellIsAPointWithItsKind() {
        finder.setSmoothing(false);
        assertThat(finder.find(walker, 15f, -8f, 15f, -4f, path)).isTrue();
        assertThat(path.size()).isEqualTo(9);
        int drops = 0;
        for (int i = 0; i < path.size(); i++) {
            drops += path.link(i) == LinkKind.DROP ? 1 : 0;
        }
        assertThat(drops).isEqualTo(1);
    }

    @Test
    void withoutAnAgentTheHeightsAreIgnored() {
        assertThat(finder.find(-5f, -13f, -13f, -13f, path)).isTrue();
        assertThat(path.length()).isLessThan(9f);
        assertThat(path.y(1)).isZero();
    }
}
