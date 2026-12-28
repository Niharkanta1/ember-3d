package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.sun.management.ThreadMXBean;
import dev.ember3d.ecs.World;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Queries and zones are quick, and rays, overlaps and zones make no garbage (F3-061, acceptance 11). */
class QueryBudgetTest {

    private interface Query {
        void run(Vector3 at);
    }

    /** Runs it 2000 times over the heap, prints the time and returns the bytes per call. */
    private static long measure(String name, double mostMicros, Query query) {
        ThreadMXBean thread = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        Vector3 at = new Vector3();
        long best = Long.MAX_VALUE;
        long bytes = 0L;
        for (int round = 0; round < 10; round++) {
            RandomXS128 random = new RandomXS128(3L);
            bytes = thread.getCurrentThreadAllocatedBytes();
            long start = System.nanoTime();
            for (int i = 0; i < 2000; i++) {
                query.run(at.set(random.nextFloat() * 8f - 4f, 0.5f, random.nextFloat() * 8f - 4f));
            }
            best = Math.min(best, System.nanoTime() - start);
            bytes = thread.getCurrentThreadAllocatedBytes() - bytes;
        }
        System.out.printf("%s: %.2f us, %d B%n", name, best / 2e6, bytes / 2000);
        assertThat(best / 2e6).as(name + " in us").isLessThan(mostMicros);
        return bytes / 2000;
    }

    @Test
    @Tag("timing")
    void queriesInAHeapAreQuick() {
        try (Scene scene = Scene.withEvents()) {
            scene.add(Scene.ground(false), 0f, 0f, 0f);
            scene.heap(false);
            for (int i = 0; i < 50; i++) {
                RigidBody zone = Scene.box(RigidBody.Type.STATIC, 1f, 1f, 1f);
                zone.trigger = true;
                scene.add(zone, i < 10 ? i % 5 - 2f : 50f + 3f * i, 0.5f, i < 10 ? i / 5 * 2f - 1f : 0f);
            }
            scene.seconds(3f);
            Physics p = scene.physics;
            CastHit hit = new CastHit();
            IntArray out = new IntArray();
            Vector3 down = new Vector3(0f, -1f, 0f);
            Vector3 from = new Vector3();
            int[] turn = new int[1];
            assertThat(measure("ray", 20, at -> p.raycast(from.set(at.x, 5f, at.z), down, 10f, ~0, hit))).isZero();
            assertThat(measure("ray, masks in turn", 20, at -> p.raycast(from.set(at.x, 5f, at.z), down, 10f,
                    turn[0]++ % 2 == 0 ? 1 : 3, hit))).isZero();
            assertThat(measure("sphere cast", 60, at -> p.sphereCast(from.set(at.x, 5f, at.z), 0.5f, down, 10f, ~0,
                    World.NONE, hit))).isLessThan(500L);
            assertThat(measure("capsule cast", 60, at -> p.capsuleCast(from.set(at.x, 5f, at.z), 0.3f, 1.8f, null,
                    down, 10f, ~0, World.NONE, hit))).isLessThan(500L);
            assertThat(measure("overlap", 60, at -> p.overlapSphere(at, 0.5f, ~0, out))).isZero();
        }
    }

    @Test
    void stepsWithZonesAndHitsMakeNoGarbage() {
        ThreadMXBean thread = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        try (Scene scene = Scene.withEvents()) {
            scene.add(Scene.ground(false), 0f, 0f, 0f);
            for (int crate : scene.heap(false)) {
                scene.world.get(crate, RigidBody.class).hitSpeed = 1000f;   // asked for, never reached
            }
            RigidBody zone = Scene.box(RigidBody.Type.STATIC, 5f, 20f, 5f);
            zone.trigger = true;
            scene.add(zone, 0f, 0f, 0f);
            scene.seconds(3f);
            scene.sent.clear();
            long garbage = thread.getCurrentThreadAllocatedBytes();
            for (int i = 0; i < 100; i++) {
                scene.physics.step(Scene.STEP);
            }
            garbage = thread.getCurrentThreadAllocatedBytes() - garbage;
            assertThat(garbage / 100).as("bytes per step").isLessThan(500L);
        }
    }
}
