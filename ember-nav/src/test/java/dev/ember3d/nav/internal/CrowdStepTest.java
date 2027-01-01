package dev.ember3d.nav.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.RandomXS128;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.recast4j.detour.NavMeshQuery;
import org.recast4j.detour.StraightPathItem;
import org.recast4j.detour.crowd.Crowd;
import org.recast4j.detour.crowd.CrowdAgent;
import org.recast4j.detour.crowd.CrowdAgentParams;
import org.recast4j.detour.crowd.CrowdConfig;
import org.recast4j.detour.crowd.ObstacleAvoidanceQuery.ObstacleAvoidanceParams;

/** Our step beside the one it was made from: Detour's own crowd, which only this test uses (F3-174, criterion 2). */
class CrowdStepTest {

    private static final int AGENTS = 50;
    private static final float STEP = 1f / 60f;
    private static final float RADIUS = 0.6f;

    private final DetourMesh mesh = dev.ember3d.nav.CrowdMeshes.level();
    private final PolyFilter[] filters = new PolyFilter[16];

    /** Detour's, with its agents in the order they came instead of a hash set's. */
    private static final class Ordered extends Crowd {
        private final List<CrowdAgent> agents = new ArrayList<>();

        Ordered(CrowdConfig config, DetourMesh mesh, PolyFilter[] filters) {
            super(config, mesh.mesh(), i -> filters[i]);
        }

        @Override
        public List<CrowdAgent> getActiveAgents() {
            return agents;
        }
    }

    private Ordered detours() {
        CrowdConfig config = new CrowdConfig(RADIUS);
        config.collisionResolveFactor = 1f;
        Ordered crowd = new Ordered(config, mesh, filters);
        int[][] patterns = {{5, 2, 1}, {5, 2, 2}, {7, 3, 3}};
        for (int i = 0; i < patterns.length; i++) {
            ObstacleAvoidanceParams params = new ObstacleAvoidanceParams();
            params.adaptiveDivs = patterns[i][0];
            params.adaptiveRings = patterns[i][1];
            params.adaptiveDepth = patterns[i][2];
            params.horizTime = 1.2f;
            params.weightCurVel = 0.25f;
            params.weightToi = 0.3f;
            crowd.setObstacleAvoidanceParams(i, params);
        }
        return crowd;
    }

    private static CrowdAgentParams params(int number) {
        CrowdAgentParams p = new CrowdAgentParams();
        p.radius = number % 7 == 0 ? RADIUS : 0.4f;
        p.height = 1.8f;
        p.maxSpeed = 3f + number % 3 * 0.5f;
        p.maxAcceleration = 8f;
        p.collisionQueryRange = p.radius * 12f;
        p.pathOptimizationRange = p.radius * 30f;
        p.separationWeight = 2f;
        p.obstacleAvoidanceType = number % 3;
        p.updateFlags = CrowdAgentParams.DT_CROWD_OBSTACLE_AVOIDANCE | CrowdAgentParams.DT_CROWD_SEPARATION
                | CrowdAgentParams.DT_CROWD_OPTIMIZE_VIS | CrowdAgentParams.DT_CROWD_OPTIMIZE_TOPO
                | (number % 5 == 0 ? 0 : CrowdAgentParams.DT_CROWD_ANTICIPATE_TURNS);
        return p;
    }

    @Test
    void walksAsDetoursCrowd() {
        for (int i = 0; i < filters.length; i++) {
            filters[i] = new PolyFilter();
        }
        Ordered theirs = detours();
        CrowdStep ours = new CrowdStep(mesh.mesh(), RADIUS, filters);
        MeshSearch search = new MeshSearch(mesh, 256);
        RandomXS128 random = new RandomXS128(5L);
        List<StepAgent> agents = new ArrayList<>();
        for (int i = 0; i < AGENTS; i++) {
            assertThat(search.random(PolyFilter.ANY, random)).isTrue();
            float[] at = {search.x, search.y, search.z};
            CrowdAgent agent = theirs.addAgent(at, params(i));
            agent.corridor.reset(search.polygon, at);
            System.arraycopy(at, 0, agent.npos, 0, 3);
            agent.state = CrowdAgent.CrowdAgentState.DT_CROWDAGENT_STATE_WALKING;
            theirs.agents.add(agent);
            CrowdAgentParams p = params(i);   // Detour's shortcuts have no effect (F3-179), ours would
            p.updateFlags &= ~(CrowdAgentParams.DT_CROWD_OPTIMIZE_VIS | CrowdAgentParams.DT_CROWD_OPTIMIZE_TOPO);
            agents.add(ours.add(search.polygon, at, p));
        }
        float farthest = 0f;
        float walked = 0f;
        for (int step = 0; step < 600; step++) {
            for (int i = 0; i < AGENTS; i++) {
                CrowdAgent agent = theirs.agents.get(i);
                if (step % 240 == i * 4 % 240 && search.random(PolyFilter.ANY, random)) {
                    float[] to = {search.x, search.y, search.z};
                    if (i % 10 == 9) {   // some by hand
                        float[] velocity = {random.nextFloat() * 4f - 2f, 0f, random.nextFloat() * 4f - 2f};
                        theirs.requestMoveVelocity(agent, velocity);
                        ours.walkAt(agents.get(i), velocity);
                    } else {
                        theirs.requestMoveTarget(agent, search.polygon, to);
                        ours.walkTo(agents.get(i), search.polygon, to);
                    }
                }
            }
            theirs.update(STEP, null);
            ours.step(STEP, false);
            for (int i = 0; i < AGENTS; i++) {
                float[] a = theirs.agents.get(i).npos;
                float[] b = agents.get(i).npos;
                farthest = Math.max(farthest, (float) Math.sqrt(MeshSearch.distanceSquared(a, b)));
                walked = Math.max(walked, theirs.agents.get(i).vel[0]);
                assertThat(corners(agents.get(i).corners)).isEqualTo(corners(theirs.agents.get(i).corners));
            }
        }
        System.out.printf("F3-174: after 10 s 50 agents are at most %.5f m from where Detour's walk%n", farthest);
        assertThat(walked).as("they do walk").isGreaterThan(2f);
        assertThat(farthest).isLessThan(0.01f);
    }

    private static String corners(List<StraightPathItem> corners) {
        StringBuilder out = new StringBuilder();
        for (StraightPathItem c : corners) {
            boolean end = (c.getFlags() & NavMeshQuery.DT_STRAIGHTPATH_END) != 0;
            out.append(Math.round(c.getPos()[0] * 10f)).append(',').append(Math.round(c.getPos()[2] * 10f))
                    .append(end ? "! " : " ");
        }
        return out.toString();
    }

    @Test
    void lookingRoundAndAvoidingMakeNoGarbage() {
        for (int i = 0; i < filters.length; i++) {
            filters[i] = new PolyFilter();
        }
        CrowdStep crowd = new CrowdStep(mesh.mesh(), RADIUS, filters);
        List<StepAgent> agents = new ArrayList<>();
        MeshSearch search = new MeshSearch(mesh, 256);
        for (int i = 0; i < 40; i++) {   // close together
            assertThat(search.nearest(i % 8, 0f, 24f + i / 8, 1f, 1f, 1f, PolyFilter.ANY)).isTrue();
            agents.add(crowd.add(search.polygon, new float[] {search.x, search.y, search.z}, params(i)));
        }
        Avoidance avoidance = new Avoidance(7, 3, 3);
        com.sun.management.ThreadMXBean threads =
                (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long least = Long.MAX_VALUE;   // the virtual machine makes something of its own now and then
        for (int block = 0; block < 10; block++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int round = 0; round < 100; round++) {
                for (int i = 0; i < agents.size(); i++) {
                    StepAgent agent = agents.get(i);
                    agent.dvel[0] = 1f;
                    agent.desiredSpeed = 3f;
                    crowd.findNear(agent);
                    avoidance.plan(agent);
                }
            }
            least = Math.min(least, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(agents.get(20).nearCount).isGreaterThan(20);
        assertThat(least).isLessThan(500L);
    }

    @Test
    void turnsStayEvenAsAgentsComeAndGo() {
        for (int i = 0; i < filters.length; i++) {
            filters[i] = new PolyFilter();
        }
        CrowdStep crowd = new CrowdStep(mesh.mesh(), RADIUS, filters);
        MeshSearch search = new MeshSearch(mesh, 256);
        RandomXS128 random = new RandomXS128(9L);
        List<StepAgent> agents = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            if (i % 60 == 0) {
                crowd.planEvery(1 + i / 60 % 4);
            }
            if (agents.size() < 5 || random.nextInt(5) < 3) {
                search.random(PolyFilter.ANY, random);
                agents.add(crowd.add(search.polygon, new float[] {search.x, search.y, search.z}, params(i)));
            } else {
                crowd.remove(agents.remove(random.nextInt(agents.size())));
            }
            crowd.step(STEP, false);
            int[] turns = crowd.turns();
            assertThat(turns[0] - turns[1]).isLessThanOrEqualTo(1);
        }
    }
}
