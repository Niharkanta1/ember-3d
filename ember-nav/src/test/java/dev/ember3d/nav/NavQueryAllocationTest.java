package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.function.IntConsumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Time and garbage of each query on a 96 m level, printed into the report (F3-096, budgets and risk 1). */
class NavQueryAllocationTest {

    private static final int POINTS = 256;

    private final NavMesh mesh = NavMeshBuilderTest.build(NavMeshBenchmarkTest.ground(), 32f);
    private final NavQuery query = new NavQuery(mesh);
    private final NavFilter filter = new NavFilter();
    private final NavPoint[] points = new NavPoint[POINTS];
    private final NavPoint out = new NavPoint();
    private final Vector3 step = new Vector3();

    /** Median time of one call in microseconds, and bytes of one call. */
    private static double[] measure(String name, int warmUp, IntConsumer call) {
        for (int i = 0; i < warmUp; i++) {
            call.accept(i);
        }
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long[] times = new long[2000];
        long before = threads.getThreadAllocatedBytes(id);
        for (int i = 0; i < times.length; i++) {
            long start = System.nanoTime();
            call.accept(i);
            times[i] = System.nanoTime() - start;
        }
        long bytes = (threads.getThreadAllocatedBytes(id) - before) / times.length;
        Arrays.sort(times);
        double median = times[times.length / 2] / 1000.0;
        System.out.printf("F3-096: %s median %.1f us, 99 of 100 under %.1f us, %d bytes%n", name, median,
                times[times.length * 99 / 100] / 1000.0, bytes);
        return new double[] {median, bytes};
    }

    @Test
    @Tag("timing")
    void queriesFitTheirBudgets() {
        RandomXS128 random = new RandomXS128(1);
        for (int i = 0; i < POINTS; i++) {
            points[i] = new NavPoint();
            query.randomPoint(filter, random, points[i]);
        }
        NavMeshPath path = new NavMeshPath();
        NavRayHit hit = new NavRayHit();
        double[] find = measure("findPath", 3000, i -> query.findPath(points[i % POINTS].position,
                points[(i * 7 + 1) % POINTS].position, filter, path));
        double[] nearest = measure("nearest", 5000, i -> query.nearest(points[i % POINTS].position, filter, out));
        double[] ray = measure("raycast", 5000, i -> query.raycast(points[i % POINTS],
                points[(i * 7 + 1) % POINTS].position, filter, hit));
        double[] move = measure("moveAlongSurface", 5000, i -> {
            NavPoint from = points[i % POINTS];
            query.moveAlongSurface(from, step.set(from.position).add(0.06f, 0f, 0.03f), filter, out);
        });
        measure("randomPointAround 10 m", 2000, i -> query.randomPointAround(points[i % POINTS], 10f, filter, random,
                out));
        measure("randomPoint", 2000, i -> query.randomPoint(filter, random, out));
        assertThat(find[0]).as("findPath, us").isLessThan(1000);
        for (double[] one : new double[][] {nearest, ray, move}) {
            assertThat(one[0]).as("us").isLessThan(50);
        }
        assertThat(find[1]).as("findPath, bytes").isLessThan(400_000);
    }

    @Test
    void waitingAndReadingAllocatesNothing() {
        NavPathRequests requests = new NavPathRequests(query, 8, 64);
        NavMeshPath path = new NavMeshPath();
        query.findPath(new Vector3(5f, 0f, 5f), new Vector3(80f, 0f, 80f), filter, path);
        NavPathRequester nobody = (id, p, found) -> { };
        Vector3 corner = new Vector3();
        double[] ours = measure("our side", 20_000, i -> {
            int id = requests.request(corner, corner, filter, nobody);
            requests.cancel(id);
            requests.update(100, 1);
            for (int k = 0; k < path.size(); k++) {
                path.corner(k, corner);
                path.kind(k);
            }
            path.length();
        });
        assertThat(ours[1]).isZero();
    }
}
