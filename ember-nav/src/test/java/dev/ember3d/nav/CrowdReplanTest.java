package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import org.junit.jupiter.api.Test;

/** Agents on a mesh that changes under them (F3-098, criterion 4). */
class CrowdReplanTest {

    private final TwoGaps level = TwoGaps.withDoor();
    private final NavMesh mesh = level.build();

    private void replace(int x, int z, NavInput input) {
        NavTileData tile = new NavTileData();
        new NavMeshBuilder(level.settings).buildTile(input, x, z, tile);
        mesh.addTile(tile);
    }

    @Test
    void aTileReplacedAheadSendsAgentsRound() {
        CrowdWorld w = new CrowdWorld(mesh);
        int[] agents = new int[8];
        for (int i = 0; i < agents.length; i++) {
            agents[i] = w.agent(4f + i % 4, 0f, 8f + 2f * (i / 4));
            w.crowd.setTarget(agents[i], new Vector3(32f + 1.5f * (i % 4), 0f, 6f + 3f * (i / 4)));
        }
        w.run(2f);
        NavInput blocked = new NavInput();
        blocked.set(level.level);
        TestLevel.box(blocked, 24f, 0f, 7f, 25f, 3f, 13f);
        replace(1, 0, blocked);
        w.run(10f);
        assertThat(w.at(agents[0]).z).as("on the way round").isGreaterThan(20f);
        w.run(15f);
        assertThat(w.arrived).hasSize(agents.length);
        assertThat(w.noWay).isEmpty();
    }

    @Test
    void aTileReplacedAgainAndAgainHoldsNobodyUp() {
        CrowdWorld w = new CrowdWorld(mesh);
        int[] agents = new int[8];
        for (int i = 0; i < agents.length; i++) {
            agents[i] = w.agent(4f + i % 4, 0f, 8f + 2f * (i / 4));
            w.crowd.setTarget(agents[i], new Vector3(36f + 1.5f * (i % 4), 0f, 6f + 3f * (i / 4)));
        }
        float seconds = 0f;
        while (w.arrived.size() < agents.length && seconds < 25f) {
            replace(1, 0, level.level);
            replace(2, 0, level.level);
            w.run(1f / 8f);
            seconds += 1f / 8f;
        }
        assertThat(w.arrived).hasSize(agents.length);
        assertThat(seconds).as("32 m at 3.5 m/s are 9 s").isLessThan(14f);
        assertThat(w.noWay).isEmpty();
    }

    @Test
    void agentsWaitAtAShutDoorAndGoOnWhenItOpens() {
        BoundingBox far = new BoundingBox(new Vector3(23f, 0f, 35f), new Vector3(26f, 2f, 41f));
        level.level.markBox(far, NavAreas.DOOR);
        NavMesh doors = level.build();
        doors.setArea(far, NavAreas.NONE);
        CrowdWorld w = new CrowdWorld(doors);
        int walking = w.agent(4f, 0f, 10f);
        w.crowd.setTarget(walking, TwoGaps.EAST);
        w.run(2f);
        doors.setArea(TwoGaps.DOOR, NavAreas.NONE);
        w.run(6f);
        assertThat(w.crowd.state(walking)).isEqualTo(CrowdState.NO_WAY);
        assertThat(w.noWay).hasSize(1);
        assertThat(w.at(walking).x).as("at the door").isBetween(22f, 23.6f);
        // Something else changes: it stays where it is.
        Vector3 at = w.at(walking).cpy();
        doors.setArea(far, NavAreas.WATER);
        doors.setArea(far, NavAreas.NONE);
        w.run(2f);
        assertThat(w.at(walking).dst(at)).isLessThan(0.3f);
        assertThat(w.crowd.state(walking)).isEqualTo(CrowdState.NO_WAY);
        assertThat(w.noWay).as("told once").hasSize(1);

        doors.setArea(TwoGaps.DOOR, NavAreas.DOOR);
        assertThat(w.until(walking, CrowdState.ARRIVED, 8f)).isPositive();
        assertThat(w.at(walking).dst(TwoGaps.EAST)).isLessThan(0.8f);
    }

    @Test
    void oneInADoorThatShutsStepsOut() {
        CrowdWorld w = new CrowdWorld(mesh);
        int agent = w.agent(24.2f, 0f, 10f);
        w.run(0.1f);
        mesh.setArea(TwoGaps.DOOR, NavAreas.NONE);
        w.run(1f);
        assertThat(Math.abs(w.at(agent).x - 24.5f)).as("beside it").isBetween(0.8f, 1.6f);
        assertThat(w.crowd.state(agent)).isEqualTo(CrowdState.IDLE);
    }

    @Test
    void aTargetWhereNothingIsBuiltYetIsWaitedFor() {
        for (int z = 0; z < 3; z++) {
            mesh.removeTile(2, z);
        }
        CrowdWorld w = new CrowdWorld(mesh);
        int agent = w.agent(4f, 0f, 10f);
        assertThat(w.crowd.setTarget(agent, new Vector3(44f, 0f, 10f))).isTrue();
        assertThat(w.crowd.setTarget(agent, new Vector3(144f, 0f, 10f))).as("never will be").isFalse();
        w.run(10f);
        assertThat(w.crowd.state(agent)).isEqualTo(CrowdState.NO_WAY);
        assertThat(w.at(agent).x).as("as near as it can").isBetween(31f, 32.2f);
        assertThat(w.noWay).hasSize(1);
        assertThat(w.arrived).isEmpty();
        replace(2, 0, level.level);
        assertThat(w.until(agent, CrowdState.ARRIVED, 6f)).isPositive();
        assertThat(w.at(agent).dst(44f, 0f, 10f)).isLessThan(0.8f);
    }
}
