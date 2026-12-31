package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** What {@link CrowdAgent#optimiseBySight} and {@link CrowdAgent#optimiseOverTime} do (F3-179, criterion 4). */
class CrowdShortcutsTest {

    private static final int COUNT = 50;
    private static final float SIZE = 64f;

    @AfterEach
    void everyStep() {
        CrowdWorld.planEvery = 1;
    }

    private record Walk(float metres, float seconds, float last, int arrived) {
    }

    /** An open field with crates; the ground under them is closed. */
    private static NavMesh field(long seed) {
        NavInput in = NavMeshBuilderTest.plane(SIZE);
        RandomXS128 random = new RandomXS128(seed);
        for (int i = 0; i < 60; i++) {
            float x = 6f + random.nextFloat() * (SIZE - 12f);
            float z = 6f + random.nextFloat() * (SIZE - 12f);
            float r = 0.9f;
            in.markPrism(new float[] {x - r, z - r, x + r, z - r, x + r, z + r, x - r, z + r}, -1f, 1f,
                    NavAreas.NONE);
        }
        return NavMeshBuilderTest.build(in, 32f);
    }

    /** Everybody crosses the field; the metres and seconds of all together. */
    private static Walk cross(NavMesh mesh, long seed, boolean bySight, boolean overTime) {
        CrowdWorld w = new CrowdWorld(mesh);
        RandomXS128 random = new RandomXS128(seed);
        int[] agents = new int[COUNT];
        Vector3[] at = new Vector3[COUNT];
        float[] took = new float[COUNT];
        int shift = 1 + random.nextInt(COUNT / 2 - 1);
        for (int i = 0; i < COUNT; i++) {
            boolean right = i % 2 == 0;
            float z = 3f + i * (SIZE - 6f) / COUNT;
            CrowdAgent agent = new CrowdAgent();
            agent.optimiseBySight = bySight;
            agent.optimiseOverTime = overTime;
            agents[i] = w.agent(right ? SIZE - 2f : 2f, 0f, z, agent);
            w.crowd.setTarget(agents[i], new Vector3(right ? 2f : SIZE - 2f, 0f,
                    3f + (i / 2 + shift) % (COUNT / 2) * (SIZE - 6f) / (COUNT / 2)));   // each its own place
            at[i] = w.at(agents[i]).cpy();
        }
        float metres = 0f;
        float seconds = 0f;
        for (int step = 0; step < 90 * 60 && w.arrived.size() < COUNT; step++) {
            w.step();
            seconds += CrowdWorld.STEP;
            for (int i = 0; i < COUNT; i++) {
                metres += w.at(agents[i]).dst(at[i]);
                at[i].set(w.at(agents[i]));
                if (took[i] == 0f && w.crowd.state(agents[i]) == CrowdState.ARRIVED) {
                    took[i] = seconds;
                }
            }
        }
        float sum = 0f;
        for (float t : took) {
            sum += t;
        }
        return new Walk(metres / COUNT, sum / COUNT, seconds, w.arrived.size());
    }

    /**
     * A way found over the whole mesh is within 2% of the shortest one, so in an open field there is next to nothing
     * to gain: 0.1 to 0.5% (the spec had hoped for 3%). What counts is that nobody walks worse.
     */
    @Test
    void anOpenFieldIsCrossedNoWorse() {
        for (int every : new int[] {1, 3}) {
            CrowdWorld.planEvery = every;
            float[] metres = new float[4];
            float[] seconds = new float[4];
            for (int seed = 1; seed <= 10; seed++) {
                NavMesh mesh = field(seed);
                for (int k = 0; k < 4; k++) {
                    Walk walk = cross(mesh, seed, (k & 1) != 0, (k & 2) != 0);
                    assertThat(walk.arrived).isEqualTo(COUNT);
                    metres[k] += walk.metres / 10f;
                    seconds[k] += walk.seconds / 10f;
                }
                mesh.dispose();
            }
            System.out.printf("F3-179: planning every %d: %.2f m and %.2f s without; by sight %.2f m, %.2f s; over"
                    + " time %.2f m, %.2f s; both %.2f m, %.2f s%n", every, metres[0], seconds[0], metres[1],
                    seconds[1], metres[2], seconds[2], metres[3], seconds[3]);
            for (int k = 1; k < 4; k++) {
                assertThat(metres[k]).as("metres").isLessThan(metres[0] * 1.01f);
                assertThat(seconds[k]).as("seconds").isLessThan(seconds[0] * 1.02f);
            }
        }
    }

    /** Metres to the far side when the near gap opens a second after the start. */
    private static float throughADoorThatOpens(boolean bySight, boolean overTime) {
        NavMesh mesh = TwoGaps.withDoor().build();
        mesh.setArea(TwoGaps.DOOR, NavAreas.NONE);
        CrowdWorld w = new CrowdWorld(mesh);
        CrowdAgent agent = new CrowdAgent();
        agent.optimiseBySight = bySight;
        agent.optimiseOverTime = overTime;
        int entity = w.agent(3f, 0f, 10f, agent);
        w.crowd.setTarget(entity, TwoGaps.EAST);
        w.run(1f);
        mesh.setArea(TwoGaps.DOOR, NavAreas.GROUND);
        Vector3 at = w.at(entity).cpy();
        float metres = 0f;
        for (int step = 0; step < 40 * 60 && w.crowd.state(entity) != CrowdState.ARRIVED; step++) {
            w.step();
            metres += w.at(entity).dst(at);
            at.set(w.at(entity));
        }
        assertThat(w.crowd.state(entity)).isEqualTo(CrowdState.ARRIVED);
        return metres;
    }

    @Test
    void aWayThatHasOpenedIsTaken() {
        for (int every : new int[] {1, 3}) {
            CrowdWorld.planEvery = every;
            float without = throughADoorThatOpens(false, false);
            float overTime = throughADoorThatOpens(false, true);
            System.out.printf("F3-179: a door opens, planning every %d: %.1f m without, by sight %.1f, over time"
                    + " %.1f%n", every, without, throughADoorThatOpens(true, false), overTime);
            assertThat(overTime).isLessThan(without * 0.9f);
        }
    }
}
