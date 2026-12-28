package dev.ember3d.navgrid;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector2;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The first game's arena (spike S3-07): 64 x 64 cells of 0.5 m with 16 blocks. Field rebuilds and A* paths fit their
 * budgets, and nothing allocates (F3-025, criteria 8-9). Timings take the best of five batches.
 */
class NavBenchmarkTest {

    private final NavGrid grid = new NavGrid(64, 64, 0.5f, -16f, -16f);
    private final FlowField field = new FlowField(grid);
    private final PathFinder finder = new PathFinder(grid);
    private final NavPath path = new NavPath();
    private final Vector2 dir = new Vector2();

    private void arena() {
        for (int bz = 0; bz < 4; bz++) {
            for (int bx = 0; bx < 4; bx++) {
                // a 2 x 2 m block grown by the agent: 6 x 6 cells
                int x0 = 6 + bx * 15;
                int z0 = 6 + bz * 15;
                for (int z = z0; z < z0 + 6; z++) {
                    for (int x = x0; x < x0 + 6; x++) {
                        grid.setWalkable(x, z, false);
                    }
                }
            }
        }
    }

    /** One rebuild towards a goal that moves round the arena, plus 60 direction reads. */
    private void fieldStep(int i) {
        float a = i * 0.37f;
        field.setGoal(12f * (float) Math.cos(a), 12f * (float) Math.sin(a));
        field.update();
        for (int k = 0; k < 60; k++) {
            field.direction(-15f + (k % 8) * 3.9f, -15f + (k / 8) * 3.9f, dir);
        }
    }

    private void pathStep(int i) {
        float a = i * 0.37f;
        finder.find(-15.7f, -15.7f + (i % 5), 15.7f * (float) Math.cos(a), 15.7f, path);
    }

    @Test
    @Tag("timing")
    void aFieldRebuildTakesUnderOneMillisecond() {
        arena();
        for (int i = 0; i < 300; i++) {
            fieldStep(i);
        }
        double ms = Double.MAX_VALUE;
        for (int batch = 0; batch < 5; batch++) {
            long start = System.nanoTime();
            for (int i = 0; i < 100; i++) {
                fieldStep(i);
            }
            ms = Math.min(ms, (System.nanoTime() - start) / 1e6 / 100);
        }
        System.out.printf("navgrid: %.4f ms per 64 x 64 field rebuild (with 60 reads)%n", ms);
        assertThat(ms).as("ms per rebuild").isLessThan(1.0);
    }

    @Test
    @Tag("timing")
    void aPathAcrossTheArenaTakesUnderHalfAMillisecond() {
        arena();
        for (int i = 0; i < 300; i++) {
            pathStep(i);
        }
        double ms = Double.MAX_VALUE;
        for (int batch = 0; batch < 5; batch++) {
            long start = System.nanoTime();
            for (int i = 0; i < 100; i++) {
                pathStep(i);
            }
            ms = Math.min(ms, (System.nanoTime() - start) / 1e6 / 100);
        }
        System.out.printf("navgrid: %.4f ms per A* path across 64 x 64%n", ms);
        assertThat(ms).as("ms per path").isLessThan(0.5);
    }

    @Test
    void rebuildsReadsAndPathsDoNotAllocate() {
        arena();
        for (int i = 0; i < 300; i++) {
            fieldStep(i);
            pathStep(i);
        }
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long before = threads.getThreadAllocatedBytes(id);
        for (int i = 0; i < 100; i++) {
            fieldStep(i);
            pathStep(i);
        }
        long allocated = threads.getThreadAllocatedBytes(id) - before;
        assertThat(allocated).as("bytes over 100 rebuilds and paths").isZero();
    }
}
