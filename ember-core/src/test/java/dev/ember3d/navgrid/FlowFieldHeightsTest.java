package dev.ember3d.navgrid;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector2;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Flow fields over heights, in parts and on a moving grid (F3-086). */
class FlowFieldHeightsTest {

    private final NavAgent walker = HeightsArea.agent(0f);
    private final NavGrid grid = HeightsArea.grid(walker);
    private final FlowField field = new FlowField(grid, walker);
    private final Vector2 dir = new Vector2();

    /** Follows the field cell by cell; returns the metres walked, or infinity if it does not get there. */
    private float follow(float x, float z) {
        float length = 0f;
        for (int i = 0; i < 1000; i++) {
            if (!field.direction(x, z, dir)) {
                return Float.POSITIVE_INFINITY;
            }
            if (dir.isZero()) {
                return length;
            }
            float ox = Math.round(dir.x) * 0.5f;
            float oz = Math.round(dir.y) * 0.5f;
            float from = grid.height(grid.cellX(x), grid.cellZ(z));
            x += ox;
            z += oz;
            float to = grid.height(grid.cellX(x), grid.cellZ(z));
            assertThat(to - from).as("up at %s, %s", x, z).isLessThanOrEqualTo(0.51f);
            assertThat(from - to).as("down at %s, %s", x, z).isLessThanOrEqualTo(1.51f);
            length += (float) Math.hypot(ox, oz);
        }
        return Float.POSITIVE_INFINITY;
    }

    @Test
    void itLeadsDownLowEdgesOneWayAndUpByRamps() {
        field.setGoal(4.25f, -11.25f);
        field.update();
        assertThat(field.reachable(4f, -16f)).as("the shelf of 1.2 m").isTrue();
        assertThat(follow(4.25f, -15.75f)).isCloseTo(4.5f, within(0.1f));
        assertThat(field.distance(4.25f, -15.75f)).as("the drop counts as three steps").isCloseTo(5.5f, within(0.01f));
        assertThat(follow(15.25f, 10.25f)).isLessThan(40f);
        assertThat(field.reachable(-13f, -13f)).as("3.5 m is too high to drop").isFalse();

        field.setGoal(4.25f, -15.75f);
        field.update();
        assertThat(field.reachable(4.25f, -11.25f)).as("no way up to the shelf").isFalse();
        assertThat(field.reachable(4.25f, -14.75f)).isTrue();
    }

    @Test
    void itAgreesWithThePathFinder() {
        PathFinder finder = new PathFinder(grid);
        NavPath path = new NavPath();
        Random random = new Random(5);
        NavAgent agent = HeightsArea.agent(1.3f);
        for (int x = 0; x < 80; x++) {
            grid.setCost(x, 30, 1 + x % 7);
        }
        FlowField jumps = new FlowField(grid, agent);
        for (int goal = 0; goal < 20; goal++) {
            float tx = random.nextInt(80) * 0.5f - 19.75f;
            float tz = random.nextInt(80) * 0.5f - 19.75f;
            jumps.setGoal(tx, tz);
            jumps.update();
            for (int i = 0; i < 30; i++) {
                float x = random.nextInt(80) * 0.5f - 19.75f;
                float z = random.nextInt(80) * 0.5f - 19.75f;
                boolean found = finder.find(agent, x, z, tx, tz, path);
                assertThat(jumps.reachable(x, z)).isEqualTo(found);
                if (found) {
                    assertThat(jumps.distance(x, z)).isCloseTo(finder.lastCost(tx, tz) * 0.05f, within(0.001f));
                }
            }
        }
    }

    @Test
    void inPartsTheOldFieldServesUntilTheNewOneIsDone() {
        field.setGoal(10f, 0f);
        field.update();
        float before = field.distance(0f, 0f);
        field.setGoal(-10f, 0f);
        assertThat(field.isPending()).isTrue();
        int parts = 1;
        while (!field.update(500)) {
            assertThat(field.distance(0f, 0f)).isEqualTo(before);
            parts++;
            assertThat(parts).isLessThan(20);
        }
        assertThat(parts).isBetween(10, 14);   // of 6400 cells
        assertThat(field.rebuilds()).isEqualTo(2);
        assertThat(field.isPending()).isFalse();
        assertThat(field.update(500)).isFalse();
        FlowField whole = new FlowField(grid, walker);
        whole.setGoal(-10f, 0f);
        whole.update();
        for (float x = -19.75f; x < 20f; x += 1.5f) {
            for (float z = -19.75f; z < 20f; z += 1.5f) {
                assertThat(field.distance(x, z)).isEqualTo(whole.distance(x, z));
            }
        }
    }

    @Test
    void aFieldStillServesAfterTheGridMoved() {
        field.setGoal(0.25f, 0.25f);
        field.update();
        field.direction(10.25f, 0.25f, dir);
        float x = dir.x;
        float z = dir.y;
        float distance = field.distance(10.25f, 0.25f);
        grid.moveBy(16, -8);
        assertThat(field.isGoal(0.25f, 0.25f)).isTrue();
        assertThat(field.distance(10.25f, 0.25f)).isEqualTo(distance);
        assertThat(field.direction(10.25f, 0.25f, dir)).isTrue();
        assertThat(dir.x).isEqualTo(x);
        assertThat(dir.y).isEqualTo(z);
        assertThat(field.reachable(25f, 0f)).as("new ground").isFalse();
        field.update(100);
        grid.moveBy(1, 0);   // in the middle of a rebuild
        while (!field.update(1000)) {
            assertThat(field.distance(10.25f, 0.25f)).isEqualTo(distance);
        }
        assertThat(field.distance(10.25f, 0.25f)).isEqualTo(distance);
        grid.moveBy(200, 0);
        field.update();
        assertThat(field.reachable(90f, 0f)).as("the goal is out of the grid").isFalse();
    }

    @Test
    void nothingIsAllocated() {
        PathFinder finder = new PathFinder(grid);
        NavPath path = new NavPath();
        for (int i = 0; i < 300; i++) {
            step(finder, path, i);
        }
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long before = threads.getThreadAllocatedBytes(id);
        for (int i = 0; i < 300; i++) {
            step(finder, path, i);
        }
        assertThat(threads.getThreadAllocatedBytes(id) - before).isLessThan(2000);   // one-off by the JVM
    }

    private void step(PathFinder finder, NavPath path, int i) {
        field.setGoal(i % 30 - 15f, 2f);
        field.update(2000);
        field.direction(4.25f, -15.75f, dir);
        finder.find(walker, 15f, 6f, i % 30 - 15f, 2f, path);
        grid.addObstacle(i % 30 - 15f, 1f, 0.8f);
        grid.removeObstacle(i % 30 - 15f, 1f, 0.8f);
    }
}
