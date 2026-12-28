package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Time and garbage of a step on a 96 m level, printed into the report (F3-097, S3-04's budgets). */
class CrowdAllocationTest {

    private final NavMesh mesh = NavMeshBuilderTest.build(NavMeshBenchmarkTest.ground(), 32f);
    private final com.sun.management.ThreadMXBean threads =
            (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    private final long id = Thread.currentThread().getId();

    /** Median milliseconds of a step, and bytes of one, with each agent sent on when it arrives. */
    private double[] measure(int count, CrowdAgent.Avoidance avoidance) {
        CrowdWorld w = new CrowdWorld(mesh);
        NavQuery query = new NavQuery(mesh);
        RandomXS128 random = new RandomXS128(count);
        NavPoint point = new NavPoint();
        int[] agents = new int[count];
        for (int i = 0; i < count; i++) {
            query.randomPoint(w.crowd.filter(0), random, point);
            CrowdAgent agent = new CrowdAgent();
            agent.avoidance = avoidance;
            agents[i] = w.agent(point.position.x, point.position.y, point.position.z, agent);
        }
        long[] times = new long[1200];
        long bytes = 0L;
        for (int i = -1200; i < times.length; i++) {
            for (int agent : agents) {
                if (w.crowd.state(agent) != CrowdState.MOVING) {
                    query.randomPoint(w.crowd.filter(0), random, point);
                    w.crowd.setTarget(agent, point.position);
                }
            }
            long before = threads.getThreadAllocatedBytes(id);
            long start = System.nanoTime();
            w.step();
            if (i >= 0) {
                times[i] = System.nanoTime() - start;
                bytes += threads.getThreadAllocatedBytes(id) - before;
            }
        }
        assertThat(w.arrived.size()).isGreaterThan(count / 4);
        Arrays.sort(times);
        double median = times[times.length / 2] / 1e6;
        System.out.printf("F3-097: a step of %d agents, %s: median %.3f ms, 99 of 100 under %.3f ms,"
                + " %.1f MB a second%n",
                count, avoidance, median, times[times.length * 99 / 100] / 1e6, bytes / times.length * 60 / 1e6);
        return new double[] {median, (double) bytes / times.length};
    }

    @Test
    @Tag("timing")
    void aStepFitsItsBudget() {
        double[] few = measure(24, CrowdAgent.Avoidance.MEDIUM);
        double[] many = measure(50, CrowdAgent.Avoidance.MEDIUM);
        measure(50, CrowdAgent.Avoidance.LOW);
        measure(50, CrowdAgent.Avoidance.HIGH);
        // The phone's budgets, with room for a slow build machine.
        assertThat(few[0]).isLessThan(1.0);
        assertThat(many[0]).isLessThan(2.0);
    }

    /** Bytes of 15 steps of agents that are off the mesh, which the crowd goes through but Detour does not. */
    private long idle(int count) {
        CrowdWorld w = new CrowdWorld(mesh);
        int[] agents = new int[count];
        for (int i = 0; i < count; i++) {
            agents[i] = w.agent(500f, 0f, 5f * i);
        }
        Vector3 out = new Vector3();
        w.run(5f);
        long before = 0L;
        for (int i = 0; i < 20; i++) {   // not a whole half second, after which the mesh is looked for again
            if (i == 5) {
                before = threads.getThreadAllocatedBytes(id);
            }
            w.step();
            for (int agent : agents) {
                w.crowd.state(agent);
                w.crowd.velocity(agent, out);
                w.crowd.nextCorner(agent, out);
            }
        }
        return threads.getThreadAllocatedBytes(id) - before;
    }

    @Test
    void theEngineSideMakesNoGarbage() {
        idle(1);
        long one = idle(1);
        long all = idle(60);
        assertThat(all - one).as("one agent %d bytes, 60 agents %d", one, all).isLessThan(2_000L);
    }
}
