package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** Agents that plan in every 3rd step only (F3-174, criteria 3 and 4): tests of their own, and the crowd's others. */
class CrowdTurnsTest {

    private static final int COUNT = 50;

    @BeforeEach
    void inTurns() {
        CrowdWorld.planEvery = 3;
    }

    @AfterEach
    void everyStep() {
        CrowdWorld.planEvery = 1;
    }

    /** What came of 50 agents that cross a doorway of 4 m from both sides. */
    private record Crossing(int arrived, float seconds, float longestStand, float nearest) {
    }

    private static Crossing cross(NavMesh mesh, long seed) {
        CrowdWorld w = new CrowdWorld(mesh);
        RandomXS128 random = new RandomXS128(seed);
        int[] agents = new int[COUNT];
        Vector3[] stood = new Vector3[COUNT];
        float[] since = new float[COUNT];
        for (int i = 0; i < COUNT; i++) {
            float x = 3f + i % 5 * 1.8f + random.nextFloat() * 0.6f;
            float z = 3f + i % 25 / 5 * 3.4f + random.nextFloat() * 0.6f;
            boolean right = i >= COUNT / 2;
            agents[i] = w.agent(right ? 40f - x : x, 0f, z);
            w.crowd.setTarget(agents[i], new Vector3(right ? x : 40f - x, 0f, z));
        }
        float seconds = 0f;
        float longest = 0f;
        float nearest = Float.MAX_VALUE;
        while (w.arrived.size() < COUNT && seconds < 30f) {
            w.step();
            seconds += CrowdWorld.STEP;
            for (int i = 0; i < COUNT; i++) {
                Vector3 at = w.at(agents[i]);
                for (int k = 0; k < i; k++) {
                    nearest = Math.min(nearest, at.dst(w.at(agents[k])));
                }
                if (stood[i] == null || at.dst(stood[i]) > 0.3f || w.crowd.state(agents[i]) == CrowdState.ARRIVED) {
                    stood[i] = at.cpy();
                    since[i] = seconds;
                }
                longest = Math.max(longest, seconds - since[i]);
            }
        }
        return new Crossing(w.arrived.size(), seconds, longest, nearest);
    }

    @Test
    void fiftyPassADoorwayInTwentyLayouts() {
        NavMesh mesh = CrowdSystemTest.doorway();
        float today = 0f;
        for (int every : new int[] {1, 3, 4}) {
            CrowdWorld.planEvery = every;
            float slowest = 0f;
            float total = 0f;
            float longest = 0f;
            float nearest = Float.MAX_VALUE;
            int late = 0;
            for (int seed = 1; seed <= 20; seed++) {
                Crossing c = cross(mesh, seed);
                late += COUNT - c.arrived;
                total += c.seconds;
                slowest = Math.max(slowest, c.seconds);
                longest = Math.max(longest, c.longestStand);
                nearest = Math.min(nearest, c.nearest);
            }
            System.out.printf("F3-174: 25 and 25 through a doorway, planning every %d: %.1f s on average, at most %.1f,"
                    + " longest stand %.1f s, nearest %.2f m%n", every, total / 20f, slowest, longest, nearest);
            if (every == 1) {
                today = longest;
            } else if (every == 3) {
                assertThat(late).as("not there after 30 s").isZero();
                assertThat(longest).as("as long as with a plan in every step").isLessThanOrEqualTo(today);
                assertThat(nearest).as("two radii are 0.8 m").isGreaterThan(0.4f);
            }
        }
    }

    @Test
    void itMayBeChangedWhileTheyWalk() {
        CrowdWorld w = new CrowdWorld(NavMeshBuilderTest.build(NavMeshBuilderTest.plane(24f), 0f));
        int agent = w.agent(4f, 0f, 4f);
        w.crowd.setTarget(agent, new Vector3(20f, 0f, 20f));
        for (int i = 0; i < 12; i++) {
            w.crowd.setPlanEvery(1 + i % 4);
            assertThat(w.crowd.planEvery()).isEqualTo(1 + i % 4);
            w.run(0.2f);
        }
        assertThat(w.until(agent, CrowdState.ARRIVED, 8f)).isPositive();
    }

    @Test
    void everyAgentMovesInEveryStep() {
        CrowdWorld w = new CrowdWorld(NavMeshBuilderTest.build(NavMeshBuilderTest.plane(24f), 0f));
        w.crowd.setPlanEvery(NavCrowd.MOST_PLAN_EVERY);
        int[] agents = new int[5];
        for (int i = 0; i < agents.length; i++) {
            agents[i] = w.agent(3f, 0f, 3f + 4f * i);
            w.crowd.setTarget(agents[i], new Vector3(21f, 0f, 3f + 4f * i));
        }
        w.run(1f);
        for (int step = 0; step < 60; step++) {
            float[] before = new float[agents.length];
            for (int i = 0; i < agents.length; i++) {
                before[i] = w.at(agents[i]).x;
            }
            w.step();
            for (int i = 0; i < agents.length; i++) {
                assertThat(w.at(agents[i]).x - before[i]).isBetween(0.05f, 0.065f);
            }
        }
    }

    @Test
    void aBrokenWayIsPlannedAnewAtOnceWhateverTheTurn() {
        float[] today = turnAtAShutDoor(1);
        float[] inTurns = turnAtAShutDoor(NavCrowd.MOST_PLAN_EVERY);
        for (int i = 0; i < today.length; i++) {
            assertThat(today[i]).as("turns to the other gap").isGreaterThan(0.05f);
            assertThat(inTurns[i]).as("agent " + i).isCloseTo(today[i], within(0.02f));
        }
    }

    /** How much four agents, one of each turn, change their velocity towards the other gap in the step after. */
    private static float[] turnAtAShutDoor(int every) {
        NavMesh mesh = TwoGaps.withDoor().build();
        CrowdWorld w = new CrowdWorld(mesh);
        w.crowd.setPlanEvery(every);
        int[] agents = new int[NavCrowd.MOST_PLAN_EVERY];
        for (int i = 0; i < agents.length; i++) {
            agents[i] = w.agent(3f + 4f * i, 0f, 10f);
            w.crowd.setTarget(agents[i], TwoGaps.EAST);
        }
        w.run(1f);
        float[] change = new float[agents.length];
        for (int i = 0; i < agents.length; i++) {
            change[i] = -w.world.get(agents[i], CrowdAgent.class).desiredVelocity.z;
        }
        mesh.setArea(TwoGaps.DOOR, NavAreas.NONE);
        w.step();
        for (int i = 0; i < agents.length; i++) {
            change[i] += w.world.get(agents[i], CrowdAgent.class).desiredVelocity.z;
        }
        return change;
    }

    @Test
    void misuseSaysWhatIsAllowed() {
        NavCrowd crowd = new NavCrowd(NavMeshBuilderTest.build(NavMeshBuilderTest.plane(24f), 0f));
        assertThat(crowd.planEvery()).isEqualTo(1);
        assertThatThrownBy(() -> crowd.setPlanEvery(6)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A crowd plans every 1 to 4 steps, not 6");
        assertThatThrownBy(() -> crowd.setPlanEvery(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Nested
    class Links extends CrowdLinksTest {
    }

    @Nested
    class Replanning extends CrowdReplanTest {
    }

    @Nested
    class ByVelocity extends CrowdVelocityModeTest {
    }

    @Nested
    class Systems extends CrowdSystemTest {
    }
}
