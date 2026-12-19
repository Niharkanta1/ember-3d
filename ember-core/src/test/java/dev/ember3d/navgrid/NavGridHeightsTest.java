package dev.ember3d.navgrid;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** Heights, links by kind, obstacles and the moving grid (F3-086). */
class NavGridHeightsTest {

    private static final int PLUS_X = 0;
    private static final int MINUS_X = 1;
    private static final int PLUS_Z = 2;
    private static final int PLUS_X_PLUS_Z = 4;

    private final NavAgent agent = new NavAgent();

    /** One row of heights on every row of the grid, cells of 0.5 m, opened for {@link #agent}. */
    private NavGrid rows(float... heights) {
        NavGrid g = new NavGrid(heights.length, 3, 0.5f, 0f, 0f);
        g.enableHeights();
        for (int z = 0; z < 3; z++) {
            for (int x = 0; x < heights.length; x++) {
                g.setHeight(x, z, heights[x]);
            }
        }
        g.openByHeights(agent, 0, 0, heights.length, 3);
        return g;
    }

    @Test
    void theKindFollowsFromTheTwoHeights() {
        NavGrid g = rows(0f, 0.4f, 0f, 0.9f, 0f, 1.4f, 0f, 1.6f, 1.6f);
        assertThat(g.link(0, 1, PLUS_X, agent)).as("a step up").isEqualTo(LinkKind.WALK);
        assertThat(g.link(1, 1, PLUS_X, agent)).as("a step down").isEqualTo(LinkKind.WALK);
        assertThat(g.link(2, 1, PLUS_X, agent)).as("0.9 m up").isEqualTo(LinkKind.JUMP);
        assertThat(g.link(3, 1, PLUS_X, agent)).as("0.9 m down").isEqualTo(LinkKind.DROP);
        assertThat(g.link(4, 1, PLUS_X, agent)).as("1.4 m up").isEqualTo(LinkKind.NONE);
        assertThat(g.link(5, 1, PLUS_X, agent)).as("1.4 m down").isEqualTo(LinkKind.DROP);
        assertThat(g.link(7, 1, MINUS_X, agent)).as("1.6 m down").isEqualTo(LinkKind.NONE);
        assertThat(g.link(5, 1, PLUS_Z, agent)).as("along the edge").isEqualTo(LinkKind.WALK);
        assertThat(g.link(5, 1, PLUS_X_PLUS_Z, agent)).as("across an edge at an angle").isEqualTo(LinkKind.NONE);
        assertThat(g.link(7, 1, PLUS_X_PLUS_Z, agent)).isEqualTo(LinkKind.WALK);
        assertThat(g.link(8, 1, PLUS_X, agent)).as("out of the grid").isEqualTo(LinkKind.NONE);

        NavAgent noJump = new NavAgent();
        noJump.jumpHeight = 0f;
        assertThat(g.link(2, 1, PLUS_X, noJump)).isEqualTo(LinkKind.NONE);
        assertThat(g.link(0, 1, PLUS_X, noJump)).isEqualTo(LinkKind.WALK);
    }

    @Test
    void aSlopeIsWalkedUpToItsSteepest() {
        agent.stepHeight = 0.1f;
        agent.maxSlope = 40f;   // 0.42 m a cell
        NavGrid g = rows(0f, 0.41f, 0.82f, 1.26f);
        assertThat(g.link(0, 1, PLUS_X, agent)).isEqualTo(LinkKind.WALK);
        assertThat(g.link(1, 1, PLUS_X_PLUS_Z, agent)).isEqualTo(LinkKind.WALK);
        assertThat(g.link(2, 1, PLUS_X, agent)).isEqualTo(LinkKind.JUMP);
    }

    @Test
    void aCliffWiderThanACellIsBlockedAndANarrowLedgeIsNot() {
        NavGrid wide = rows(0f, 0f, 1.2f, 2.4f, 2.4f);
        assertThat(wide.isWalkable(1, 1)).isTrue();
        assertThat(wide.isWalkable(2, 1)).as("half way up 2.4 m").isFalse();
        assertThat(wide.isWalkable(3, 1)).isTrue();
        NavGrid ledge = rows(0f, 0f, 1.2f, 1.2f);
        assertThat(ledge.isWalkable(1, 1)).isTrue();
        assertThat(ledge.isWalkable(2, 1)).isTrue();
        NavGrid hole = rows(0f, Float.NaN, 0f);
        assertThat(hole.isWalkable(1, 1)).isFalse();
        assertThat(hole.isWalkable(0, 1)).isTrue();
    }

    @Test
    void withoutHeightsEveryOpenCellIsWalked() {
        NavGrid g = new NavGrid(3, 3, 0.5f, 0f, 0f);
        g.setWalkable(2, 1, false);
        assertThat(g.height(1, 1)).isNaN();
        assertThat(g.link(0, 0, PLUS_X, agent)).isEqualTo(LinkKind.WALK);
        assertThat(g.link(1, 1, PLUS_X, agent)).isEqualTo(LinkKind.NONE);
        assertThatThrownBy(() -> g.setHeight(0, 0, 1f)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("enableHeights()");
    }

    @Test
    void valuesOutOfRangeAreRefusedByName() {
        NavGrid g = rows(0f, 0f);
        agent.maxDrop = -1f;
        assertThatThrownBy(() -> g.link(0, 0, 0, agent)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("maxDrop must be >= 0 (was -1.0)");
        agent.maxDrop = 1f;
        agent.maxSlope = 90f;
        assertThatThrownBy(() -> new FlowField(g, agent)).hasMessageContaining("maxSlope");
        agent.maxSlope = 45f;
        agent.jumpCost = 0;
        assertThatThrownBy(() -> new PathFinder(g).find(agent, 0f, 0f, 1f, 1f, new NavPath()))
                .hasMessageContaining("jumpCost");
        assertThatThrownBy(() -> g.link(0, 0, 8, new NavAgent())).hasMessageContaining("direction");
    }

    @Test
    void obstaclesBlockOnTopOfTheMarksUntilAllAreGone() {
        NavGrid g = new NavGrid(9, 9, 0.5f, 0f, 0f);
        g.setWalkable(4, 4, false);
        int version = g.version();
        g.addObstacle(2.25f, 2.25f, 0.6f);
        g.addObstacle(2.75f, 2.25f, 0.6f);
        assertThat(g.version()).isNotEqualTo(version);
        assertThat(g.isWalkable(3, 4)).isFalse();
        assertThat(g.isWalkable(5, 4)).isFalse();
        assertThat(g.isWalkable(2, 4)).isTrue();
        g.removeObstacle(2.25f, 2.25f, 0.6f);
        assertThat(g.isWalkable(3, 4)).isTrue();
        assertThat(g.isWalkable(5, 4)).as("the other one").isFalse();
        g.setWalkable(5, 4, true);
        assertThat(g.isWalkable(5, 4)).isFalse();
        g.removeObstacle(2.75f, 2.25f, 0.6f);
        assertThat(g.isWalkable(5, 4)).isTrue();
        assertThat(g.isWalkable(4, 4)).as("marked").isFalse();
    }

    @Test
    void aMovedGridKeepsWhatIsStillInside() {
        for (int[] by : new int[][] {{3, 0}, {-3, 0}, {0, 2}, {0, -2}, {2, 3}, {-3, 2}, {1, -4}, {-2, -1}, {20, 0}}) {
            NavGrid g = new NavGrid(8, 7, 0.5f, -2f, 3f);
            g.enableHeights();
            for (int z = 0; z < 7; z++) {
                for (int x = 0; x < 8; x++) {
                    g.setHeight(x, z, 10 * z + x);
                    g.setCost(x, z, 1 + 10 * z + x);
                    g.setWalkable(x, z, (x + z) % 3 != 0);
                }
            }
            g.addObstacle(0f, 4f, 3f);
            g.moveBy(by[0], by[1]);
            assertThat(g.originX()).isEqualTo(-2f + by[0] * 0.5f);
            assertThat(g.originZ()).isEqualTo(3f + by[1] * 0.5f);
            for (int z = 0; z < 7; z++) {
                for (int x = 0; x < 8; x++) {
                    int ox = x + by[0];
                    int oz = z + by[1];
                    boolean kept = ox >= 0 && ox < 8 && oz >= 0 && oz < 7;
                    assertThat(g.isWalkable(x, z)).isEqualTo(kept && (ox + oz) % 3 != 0);
                    assertThat(g.height(x, z)).isEqualTo(Float.valueOf(kept ? 10 * oz + ox : Float.NaN));
                    assertThat(g.cost(x, z)).isEqualTo(kept ? 1 + 10 * oz + ox : 1);
                }
            }
        }
    }
}
