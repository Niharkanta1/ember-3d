package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Agents that jump, drop and climb (F3-097, criterion 3). */
class CrowdLinksTest {

    private static final int ID = 7;

    /** A floor and a ledge 3 m over it, joined only by one link: from the ledge's edge at x 10 down to x 12. */
    private static CrowdWorld ledge(NavLinkKind kind, boolean bothWays, float endX) {
        NavInput in = new NavInput();
        TestLevel.floor(in, 10f, 0f, 0f, 24f, 12f);
        TestLevel.box(in, 0f, 0f, 0f, 10f, 3f, 12f);
        in.addLink(new Vector3(9.4f, 3f, 6f), new Vector3(endX, 0f, 6f), 0.6f, bothWays, kind, ID);
        return new CrowdWorld(NavMeshBuilderTest.build(in, 0f));
    }

    private static void untilReached(CrowdWorld w) {
        for (int i = 0; i < 600 && w.links.isEmpty(); i++) {
            w.step();
        }
        assertThat(w.links).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"DROP, 0.4", "JUMP, 0.6", "DOOR, 0.3", "LADDER, 4.0", "CUSTOM, 1.1"})
    void anAgentTakesALinkInItsTime(NavLinkKind kind, float seconds) {
        CrowdWorld w = ledge(kind, false, 12f);
        int agent = w.agent(3f, 3f, 6f);
        w.crowd.setTarget(agent, new Vector3(20f, 0f, 6f));
        untilReached(w);
        CrowdLinkReached link = w.links.get(0);
        assertThat(link.entity()).isEqualTo(agent);
        assertThat(link.kind()).isEqualTo(kind);
        assertThat(link.userId()).isEqualTo(ID);
        assertThat(link.start().epsilonEquals(9.4f, 3f, 6f, 0.4f)).as("%s", link.start()).isTrue();
        assertThat(link.end().epsilonEquals(12f, 0f, 6f, 0.4f)).as("%s", link.end()).isTrue();
        assertThat(w.at(agent)).isEqualTo(link.start());
        assertThat(w.crowd.state(agent)).isEqualTo(CrowdState.ON_LINK);
        Vector3 corner = new Vector3();
        assertThat(w.crowd.nextCorner(agent, corner)).isTrue();
        assertThat(corner).isEqualTo(link.end());

        float highest = 0f;
        int steps = 0;
        while (w.crowd.state(agent) == CrowdState.ON_LINK && steps < 600) {
            w.step();
            steps++;
            highest = Math.max(highest, w.at(agent).y);
        }
        assertThat(steps * CrowdWorld.STEP).isEqualTo(seconds, within(0.1f));
        assertThat(w.at(agent).dst(link.end())).as("at the end").isLessThan(0.05f);
        if (kind == NavLinkKind.JUMP) {
            assertThat(highest).isGreaterThan(link.start().y + 0.05f);
        }
        assertThat(w.until(agent, CrowdState.ARRIVED, 10f)).isPositive();
        assertThat(w.links).hasSize(1);
        assertThat(w.noWay).isEmpty();
    }

    @Test
    void aLinkIsClimbedBackAndTakesTheTimeSet() {
        CrowdWorld w = ledge(NavLinkKind.LADDER, true, 10.6f);
        w.system.setLinkTime(NavLinkKind.LADDER, 1f);
        int agent = w.agent(20f, 0f, 6f);
        w.crowd.setTarget(agent, new Vector3(2f, 3f, 6f));
        untilReached(w);
        assertThat(w.links.get(0).start().y).isLessThan(0.5f);
        w.run(1.05f);
        assertThat(w.crowd.state(agent)).isEqualTo(CrowdState.MOVING);
        assertThat(w.at(agent).y).isEqualTo(3f, within(0.4f));
        assertThat(w.until(agent, CrowdState.ARRIVED, 10f)).isPositive();
    }

    @Test
    void aGameMovesTheAgentItself() {
        CrowdWorld w = ledge(NavLinkKind.DROP, false, 12f);
        w.system.handleLinks = false;
        int agent = w.agent(3f, 3f, 6f);
        w.crowd.setTarget(agent, new Vector3(20f, 0f, 6f));
        untilReached(w);
        Vector3 start = w.at(agent).cpy();
        w.run(2f);
        assertThat(w.at(agent)).as("it waits").isEqualTo(start);
        assertThat(w.crowd.state(agent)).isEqualTo(CrowdState.ON_LINK);
        w.at(agent).set(11f, 1f, 6f);
        w.step();
        assertThat(w.at(agent)).as("the game's place is kept").isEqualTo(new Vector3(11f, 1f, 6f));
        w.crowd.finishLink(agent);
        assertThat(w.crowd.state(agent)).isEqualTo(CrowdState.MOVING);
        assertThat(w.at(agent)).isEqualTo(w.links.get(0).end());
        w.crowd.finishLink(agent);   // nothing more to finish
        assertThat(w.until(agent, CrowdState.ARRIVED, 10f)).isPositive();
        assertThat(w.links).hasSize(1);
    }

    @Test
    void anAgentSteeredByVelocityIsToldTheWayOver() {
        CrowdWorld w = ledge(NavLinkKind.DROP, false, 12f);
        CrowdAgent component = new CrowdAgent();
        component.mode = CrowdAgent.Mode.DESIRED_VELOCITY;
        int agent = w.agent(3f, 3f, 6f, component);
        w.crowd.setTarget(agent, new Vector3(20f, 0f, 6f));
        for (int i = 0; i < 900 && w.arrived.isEmpty(); i++) {
            w.step();
            w.at(agent).mulAdd(component.desiredVelocity, CrowdWorld.STEP);
            if (!w.links.isEmpty() && w.crowd.state(agent) == CrowdState.MOVING) {
                assertThat(w.at(agent).y).isLessThan(0.5f);
            }
        }
        assertThat(w.links).hasSize(1);
        assertThat(w.arrived).hasSize(1);
        assertThat(w.at(agent).dst(20f, 0f, 6f)).isLessThan(0.8f);
    }

    @Test
    void oneStoppedOnALinkComesToItsEnd() {
        CrowdWorld w = ledge(NavLinkKind.JUMP, false, 12f);
        int agent = w.agent(3f, 3f, 6f);
        w.crowd.setTarget(agent, new Vector3(20f, 0f, 6f));
        untilReached(w);
        w.run(0.2f);
        w.crowd.stop(agent);
        assertThat(w.crowd.state(agent)).isEqualTo(CrowdState.ON_LINK);
        w.run(1f);
        assertThat(w.crowd.state(agent)).isEqualTo(CrowdState.IDLE);
        assertThat(w.at(agent).dst(w.links.get(0).end())).isLessThan(0.1f);
    }

    @Test
    void severalDropOneAfterTheOther() {
        CrowdWorld w = ledge(NavLinkKind.DROP, false, 12f);
        for (int i = 0; i < 12; i++) {
            int agent = w.agent(2f + i % 4 * 1.5f, 3f, 3f + i / 4 * 3f);
            w.crowd.setTarget(agent, new Vector3(16f + i % 4 * 1.8f, 0f, 3f + i / 4 * 3f));
        }
        w.run(20f);
        assertThat(w.links).hasSize(12);
        assertThat(w.arrived).hasSize(12);
    }
}
