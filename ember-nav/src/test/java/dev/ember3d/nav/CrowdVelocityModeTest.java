package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.Test;

/** Agents that something else moves by their wanted velocity (F3-097, criterion 2). */
class CrowdVelocityModeTest {

    private final CrowdAgent component = new CrowdAgent();

    private CrowdWorld world(NavInput in) {
        component.mode = CrowdAgent.Mode.DESIRED_VELOCITY;
        return new CrowdWorld(NavMeshBuilderTest.build(in, 0f));
    }

    private void moveBy(CrowdWorld w, int agent, float pushX, float pushZ) {
        Vector3 v = component.desiredVelocity;
        w.at(agent).add((v.x + pushX) * CrowdWorld.STEP, v.y * CrowdWorld.STEP, (v.z + pushZ) * CrowdWorld.STEP);
    }

    @Test
    void anAgentHeldBackIsFollowedAndArrives() {
        CrowdWorld w = world(NavMeshBuilderTest.plane(24f));
        int agent = w.agent(4f, 0f, 12f, component);
        w.crowd.setTarget(agent, new Vector3(20f, 0f, 12f));
        w.step();
        assertThat(w.at(agent)).as("the crowd does not move it").isEqualTo(new Vector3(4f, 0f, 12f));
        assertThat(w.crowd.nextCorner(agent, new Vector3())).isTrue();

        // Two seconds against a push: sideways, and back faster than it walks.
        for (int i = 0; i < 120; i++) {
            moveBy(w, agent, i < 60 ? 0f : -5f, 4f);
            w.step();
        }
        Vector3 pushed = w.at(agent).cpy();
        assertThat(pushed.z).isGreaterThan(14f);
        assertThat(w.crowd.velocity(agent, new Vector3()).x).as("how it really goes").isLessThan(0f);
        assertThat(component.desiredVelocity.x).as("where it wants to").isGreaterThan(2f);
        assertThat(component.desiredVelocity.z).as("back to its way from where it is").isLessThan(-0.2f);
        assertThat(w.arrived).isEmpty();
        for (int i = 0; i < 600 && w.arrived.isEmpty(); i++) {
            moveBy(w, agent, 0f, 0f);
            w.step();
        }
        assertThat(w.arrived).hasSize(1);
        assertThat(w.at(agent).dst(20f, 0f, 12f)).isLessThan(0.6f);
    }

    /** Found with F3-100: both wanted to stand, for seconds. */
    @Test
    void agentsThatStandInEachOtherArePushedApart() {
        CrowdWorld w = world(NavMeshBuilderTest.plane(24f));
        CrowdAgent second = new CrowdAgent();
        second.mode = CrowdAgent.Mode.DESIRED_VELOCITY;
        int a = w.agent(11.8f, 0f, 12f, component);
        int b = w.agent(12.1f, 0f, 12f, second);
        for (int i = 0; i < 60; i++) {
            w.step();
            w.at(a).mulAdd(component.desiredVelocity, CrowdWorld.STEP);
            w.at(b).mulAdd(second.desiredVelocity, CrowdWorld.STEP);
        }
        assertThat(w.at(a).dst(w.at(b))).isGreaterThan(0.75f);
        assertThat(w.at(a).dst(11.95f, 0f, 12f)).as("not farther than it must").isLessThan(0.6f);
    }

    @Test
    void anAgentThrownOffItsFloorGoesOnFromBelow() {
        CrowdWorld w = world(TestLevel.build());
        int agent = w.agent(8f, 4f, 17f, component);   // on the bridge
        w.crowd.setTarget(agent, new Vector3(8f, 4f, 15f));
        w.step();
        w.at(agent).set(8f, 0f, 24f);
        w.step();
        Vector3 corner = new Vector3();
        assertThat(w.crowd.nextCorner(agent, corner)).isTrue();
        for (int i = 0; i < 60 * 40 && w.arrived.isEmpty(); i++) {
            moveBy(w, agent, 0f, 0f);
            w.at(agent).y = groundUnderBridgeOrOn(w.at(agent));
            w.step();
        }
        assertThat(w.arrived).as("%s", w.at(agent)).hasSize(1);
        assertThat(w.at(agent).y).isEqualTo(4f);
    }

    /** The height it walks at: up the ramps at both ends of the bridge. */
    private static float groundUnderBridgeOrOn(Vector3 p) {
        if (p.z < 14f || p.z > 20f) {
            return 0f;
        }
        float slope = TestLevel.tan(20f);
        float left = 4f + (p.x - 2f) * slope;
        float right = 4f - (p.x - 14f) * slope;
        return Math.max(0f, Math.min(4f, Math.min(left, right)));
    }
}
