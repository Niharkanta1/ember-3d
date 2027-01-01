package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.testing.Workers;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** What changes cost the frame, on 96 m of ground in tiles of 32 m, printed into the report (F3-098's budgets). */
class NavChangesBenchmarkTest {

    private final NavInput ground = NavMeshBenchmarkTest.ground();
    private final NavMeshSettings settings = NavMeshBuilderTest.settings(32f);
    private final NavMesh mesh = new NavMeshBuilder(settings).build(ground);
    private final com.sun.management.ThreadMXBean threads =
            (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    private final long id = Thread.currentThread().getId();

    private static double[] times(int count, Runnable work) {
        double[] times = new double[count];
        for (int i = -count; i < count; i++) {
            long start = System.nanoTime();
            work.run();
            if (i >= 0) {
                times[i] = (System.nanoTime() - start) / 1e6;
            }
        }
        Arrays.sort(times);
        return times;
    }

    @Test
    @Tag("timing")
    void aDoorIsSwitchedInNoTime() {
        BoundingBox door = new BoundingBox(new Vector3(36f, -50f, 36f), new Vector3(60f, 50f, 60f));
        boolean[] shut = {false};
        int polygons = mesh.setArea(door, NavAreas.DOOR);
        assertThat(polygons).isPositive();
        double[] t = times(500, () -> {
            shut[0] = !shut[0];
            mesh.setArea(door, shut[0] ? NavAreas.NONE : NavAreas.GROUND);
        });
        System.out.printf("F3-098: setArea over %d polygons: median %.4f ms, 99 of 100 under %.4f ms%n",
                polygons, t[250], t[495]);
        assertThat(t[250]).isLessThan(0.1);
    }

    @Test
    @Tag("timing")
    void obstaclesAndTilesCostTheFrameLittle() throws InterruptedException {
        World world = new World(true);
        NavBuilds builds = new NavBuilds(settings);
        Workers.first();
        try {
            NavTileSource source = (x, z, out) -> {
                out.set(ground);
                return true;
            };
            MeshObstacleSystem system = new MeshObstacleSystem(world, mesh, source, builds);
            world.addSystem(system);
            Transform[] crates = new Transform[60];
            for (int i = 0; i < crates.length; i++) {
                int crate = world.create();
                crates[i] = world.add(crate, new Transform());
                crates[i].teleport(8f + i % 10 * 9f, 1f, 8f + i / 10 * 15f);
                world.add(crate, new MeshObstacle());
            }
            double[] settled = new double[40];
            for (int round = -1; round < settled.length; round++) {
                if (round >= 0) {
                    crates[round].position.x += 2f;   // in one tile or at the seam of two
                }
                long start = System.nanoTime();
                do {
                    world.runPhase(Phase.UPDATE, MeshObstacleSystemTest.TIME);
                    Thread.sleep(1);
                } while (system.dirtyTiles() > 0);
                if (round >= 0) {
                    settled[round] = (System.nanoTime() - start) / 1e6;
                }
            }
            Arrays.sort(settled);
            System.out.printf("F3-098: a crate moved, its tiles of 32 m in the mesh after: median %.1f ms, worst"
                    + " %.1f ms%n", settled[20], settled[39]);
            assertThat(settled[39]).isLessThan(500.0);

            double[] t = times(2000, () -> world.runPhase(Phase.UPDATE, MeshObstacleSystemTest.TIME));
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 1000; i++) {
                world.runPhase(Phase.UPDATE, MeshObstacleSystemTest.TIME);
            }
            long bytes = (threads.getThreadAllocatedBytes(id) - before) / 1000;
            System.out.printf("F3-098: a frame with 60 obstacles at rest: median %.4f ms, %d bytes%n", t[1000], bytes);
            assertThat(bytes).isLessThan(64L);

            NavStreamer streamer = new NavStreamer(mesh, source, builds);
            streamer.tilesPerFrame = 9;
            do {
                streamer.update(48f, 48f);
                Thread.sleep(1);
            } while (!streamer.complete());
            before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 1000; i++) {
                streamer.update(48f, 48f);
            }
            bytes = (threads.getThreadAllocatedBytes(id) - before) / 1000;
            assertThat(bytes).as("a frame of a streamer at rest").isLessThan(64L);
        } finally {
            builds.dispose();
        }
    }
}
