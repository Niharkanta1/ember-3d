package dev.ember3d.navgrid;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import org.junit.jupiter.api.Test;

/** Props that stand in the way, move and break (F3-086, "dynamic obstacles"). */
class NavObstaclesTest {

    private final World world = new World(false);
    private final NavGrid grid = new NavGrid(40, 40, 0.5f, -10f, -10f);
    private final NavObstacles obstacles = new NavObstacles(world, grid, 0.4f);

    NavObstaclesTest() {
        world.addSystem(obstacles);
    }

    private int crate(float x, float z) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        world.add(e, new NavObstacle(0.4f));
        return e;
    }

    private boolean open(float x, float z) {
        return grid.isWalkable(grid.cellX(x), grid.cellZ(z));
    }

    private void step() {
        world.runPhase(Phase.FIXED, new TimeState(1f / 60f));
    }

    @Test
    void itBlocksItsCellsFollowsAfterAMetreAndOpensThemWhenGone() {
        int e = crate(0.25f, 0.25f);
        step();
        assertThat(open(0.25f, 0.25f)).isFalse();
        assertThat(open(0.75f, 0.25f)).as("within both radii").isFalse();
        assertThat(open(1.25f, 0.25f)).isTrue();
        int version = grid.version();
        world.get(e, Transform.class).teleport(1.15f, 0f, 0.25f);
        step();
        assertThat(grid.version()).as("less than a metre").isEqualTo(version);
        world.get(e, Transform.class).teleport(3.25f, 0f, 0.25f);
        step();
        assertThat(open(0.25f, 0.25f)).isTrue();
        assertThat(open(3.25f, 0.25f)).isFalse();
        world.destroy(e);
        step();
        assertThat(open(3.25f, 0.25f)).isTrue();
        assertThat(obstacles.count()).isZero();
    }

    @Test
    void manyAreLookedAtInTurn() {
        for (int i = 0; i < 300; i++) {
            crate(-9.75f + i % 20, -9.75f + i / 20);
        }
        step();
        assertThat(obstacles.count()).isEqualTo(128);
        step();
        step();
        assertThat(obstacles.count()).isEqualTo(300);
        for (int i = 0; i < 30; i++) {
            world.destroy(world.family(NavObstacle.class).entities().get(i * 7));
        }
        for (int i = 0; i < 4; i++) {
            step();
        }
        assertThat(obstacles.count()).isEqualTo(270);
    }

    @Test
    void theyStandAgainAfterTheGridMoved() {
        crate(0.25f, 0.25f);
        crate(12.25f, 0.25f);   // beyond the edge
        obstacles.updateAll();
        assertThat(open(0.25f, 0.25f)).isFalse();
        grid.moveBy(10, 0);
        assertThat(open(0.25f, 0.25f)).isTrue();
        step();
        assertThat(open(0.25f, 0.25f)).isFalse();
        for (int z = 0; z < 40; z++) {
            for (int x = 30; x < 40; x++) {
                grid.setWalkable(x, z, true);
            }
        }
        assertThat(open(12.25f, 0.25f)).isFalse();
        assertThat(open(13.25f, 0.25f)).isTrue();
    }
}
