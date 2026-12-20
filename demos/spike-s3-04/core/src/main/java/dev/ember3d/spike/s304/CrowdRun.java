package dev.ember3d.spike.s304;

import java.util.Arrays;
import java.util.function.Consumer;
import org.recast4j.detour.DefaultQueryFilter;
import org.recast4j.detour.FindNearestPolyResult;
import org.recast4j.detour.FindRandomPointResult;
import org.recast4j.detour.NavMesh;
import org.recast4j.detour.NavMeshQuery;
import org.recast4j.detour.Result;
import org.recast4j.detour.crowd.Crowd;
import org.recast4j.detour.crowd.CrowdAgent;
import org.recast4j.detour.crowd.CrowdAgentParams;
import org.recast4j.detour.crowd.CrowdConfig;
import org.recast4j.detour.crowd.ObstacleAvoidanceQuery.ObstacleAvoidanceParams;

/**
 * Item 5: a crowd chasing a target that moves every 20 s between the level's hard places (the platform, the bridge's
 * deck, the road under it, the upper floor, the 1 m block, the far side), stepped once a frame at 60 Hz. Measures a
 * step, garbage and collections, and how long agents stand stuck away from their target.
 */
final class CrowdRun {

    private static final float[][] TARGETS = {
            {15f, 3f, 20f}, {50f, 4f, 65f}, {50f, 0f, 64f}, {20f, 4f, 85f}, {75f, 1f, 30f}, {90f, 0f, 50f}};
    private static final float STEP = 1f / 60f;
    private static final float SWITCH_SECONDS = 20f;

    private final String name;
    private final int agents;
    private final float seconds;
    private final Consumer<String> report;
    private final Crowd crowd;
    private final NavMeshQuery query;
    private final DefaultQueryFilter filter = new DefaultQueryFilter();
    private final CrowdAgent[] members;
    private final float[][] last;
    private final double[] steps;
    private int step;
    private float time;
    private int target = -1;
    private float stuckSeconds;
    private int arrived;
    private int asked;
    private final long bytes0;
    private final long gc0;
    private final long gcMillis0;
    private final long blocking0;

    CrowdRun(String name, NavMesh mesh, int agents, int avoidance, float seconds, Consumer<String> report) {
        this.name = name;
        this.agents = agents;
        this.seconds = seconds;
        this.report = report;
        crowd = new Crowd(new CrowdConfig(0.6f), mesh);
        ObstacleAvoidanceParams low = new ObstacleAvoidanceParams();
        low.adaptiveDivs = 5;
        low.adaptiveRings = 2;
        low.adaptiveDepth = 1;
        ObstacleAvoidanceParams medium = new ObstacleAvoidanceParams();
        medium.adaptiveDivs = 5;
        medium.adaptiveRings = 2;
        medium.adaptiveDepth = 2;
        crowd.setObstacleAvoidanceParams(0, low);
        crowd.setObstacleAvoidanceParams(1, medium);
        query = new NavMeshQuery(mesh);
        NavMeshQuery.FRand random = new NavMeshQuery.FRand(agents);
        members = new CrowdAgent[agents];
        last = new float[agents][3];
        for (int i = 0; i < agents; i++) {
            CrowdAgentParams p = new CrowdAgentParams();
            p.radius = 0.4f;
            p.height = 1.8f;
            p.maxAcceleration = 8f;
            p.maxSpeed = 3.5f;
            p.collisionQueryRange = p.radius * 12f;
            p.pathOptimizationRange = p.radius * 30f;
            p.separationWeight = 2f;
            p.updateFlags = CrowdAgentParams.DT_CROWD_ANTICIPATE_TURNS | CrowdAgentParams.DT_CROWD_OBSTACLE_AVOIDANCE
                    | CrowdAgentParams.DT_CROWD_SEPARATION | CrowdAgentParams.DT_CROWD_OPTIMIZE_VIS
                    | CrowdAgentParams.DT_CROWD_OPTIMIZE_TOPO;
            p.obstacleAvoidanceType = avoidance;
            Result<FindRandomPointResult> start = query.findRandomPoint(filter, random);
            members[i] = crowd.addAgent(start.result.getRandomPt(), p);
        }
        steps = new double[(int) (seconds * 60f) + 1];
        bytes0 = SpikeDemo.allocatedBytes.getAsLong();
        gc0 = SpikeDemo.gcCount.getAsLong();
        gcMillis0 = SpikeDemo.gcMillis.getAsLong();
        blocking0 = SpikeDemo.blockingGcMillis.getAsLong();
    }

    boolean done() {
        return step >= steps.length;
    }

    /** One fixed step of the crowd; returns its time in ms. */
    double step() {
        if (time >= (target + 1) * SWITCH_SECONDS) {
            if (target >= 0) {
                countArrived();
            }
            target++;
            float[] goal = TARGETS[target % TARGETS.length];
            Result<FindNearestPolyResult> near = query.findNearestPoly(goal, new float[] {2f, 1f, 2f}, filter);
            for (CrowdAgent agent : members) {
                crowd.requestMoveTarget(agent, near.result.getNearestRef(), near.result.getNearestPos());
            }
        }
        long t0 = System.nanoTime();
        crowd.update(STEP, null);
        double ms = (System.nanoTime() - t0) / 1e6;
        steps[step++] = ms;
        time += STEP;
        if (step % 180 == 0) {
            float[] goal = TARGETS[target % TARGETS.length];
            for (int i = 0; i < agents; i++) {
                float[] p = members[i].npos;
                boolean still = Bench.dist(p, last[i]) < 0.3f;
                if (still && Bench.dist(p, goal) > 8f) {
                    stuckSeconds += 3f;
                }
                System.arraycopy(p, 0, last[i], 0, 3);
            }
        }
        if (done()) {
            countArrived();
            finish();
        }
        return ms;
    }

    private void countArrived() {
        float[] goal = TARGETS[target % TARGETS.length];
        for (CrowdAgent agent : members) {
            asked++;
            if (Bench.dist(agent.npos, goal) < 6f && Math.abs(agent.npos[1] - goal[1]) < 1.5f) {
                arrived++;
            }
        }
    }

    private void finish() {
        long bytes = SpikeDemo.allocatedBytes.getAsLong() - bytes0;
        double[] sorted = steps.clone();
        Arrays.sort(sorted);
        report.accept(String.format("Crowd %s, %d agents, %.0f s: a step %s ms; %d KB allocated a second; %d"
                + " collections, %d ms in all (%d ms blocking); within 6 m of the target after 20 s: %d of %d; %.0f agent-seconds"
                + " stuck", name, agents, seconds, Bench.stats(steps), bytes / 1024 / (long) seconds,
                SpikeDemo.gcCount.getAsLong() - gc0, SpikeDemo.gcMillis.getAsLong() - gcMillis0,
                SpikeDemo.blockingGcMillis.getAsLong() - blocking0, arrived, asked, stuckSeconds));
    }

    CrowdAgent[] members() {
        return members;
    }
}
