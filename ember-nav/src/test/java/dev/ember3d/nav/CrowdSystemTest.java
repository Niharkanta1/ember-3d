package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.FieldInfo;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import org.junit.jupiter.api.Test;

/** Crowds in doorways, their events, slots and misuse (F3-097, criteria 1 and 4). */
class CrowdSystemTest {

    /** 40 x 20 m, cut in two at x 20 by a wall with a doorway of 4 m from z 8 to 12. */
    private static NavMesh doorway() {
        NavInput in = new NavInput();
        TestLevel.floor(in, 0f, 0f, 0f, 40f, 20f);
        TestLevel.box(in, 19.5f, 0f, -1f, 20.5f, 1.5f, 8f);
        TestLevel.box(in, 19.5f, 0f, 12f, 20.5f, 1.5f, 21f);
        return NavMeshBuilderTest.build(in, 0f);
    }

    @Test
    void fiftyAgentsPassADoorwayFromBothSides() {
        CrowdWorld w = new CrowdWorld(doorway());
        int[] agents = new int[50];
        Vector3 to = new Vector3();
        for (int i = 0; i < 50; i++) {
            float x = 3f + (i % 5) * 1.8f;
            float z = 3f + (i % 25) / 5 * 3.4f;
            boolean right = i >= 25;
            agents[i] = w.agent(right ? 40f - x : x, 0f, z);
            to.set(right ? x : 40f - x, 0f, z);
            assertThat(w.crowd.setTarget(agents[i], to)).isTrue();
        }
        // When an agent last left the place where it stood, to 0.3 m.
        Vector3[] stood = new Vector3[50];
        float[] since = new float[50];
        float longest = 0f;
        float closest = Float.MAX_VALUE;
        float seconds = 0f;
        while (w.arrived.size() < 50 && seconds < 30f) {
            w.step();
            seconds += CrowdWorld.STEP;
            for (int i = 0; i < 50; i++) {
                Vector3 at = w.at(agents[i]);
                for (int k = 0; k < i; k++) {
                    closest = Math.min(closest, at.dst(w.at(agents[k])));
                }
                if (stood[i] == null || at.dst(stood[i]) > 0.3f || w.crowd.state(agents[i]) == CrowdState.ARRIVED) {
                    stood[i] = at.cpy();
                    since[i] = seconds;
                }
                longest = Math.max(longest, seconds - since[i]);
            }
        }
        System.out.printf("F3-097: 25 and 25 agents through a doorway of 4 m: %.1f s, longest stand %.1f s,"
                + " nearest %.2f m%n", seconds, longest, closest);
        assertThat(w.arrived).hasSize(50);
        assertThat(longest).isLessThan(3f);
        assertThat(w.noWay).isEmpty();
        assertThat(closest).as("two radii are 0.8 m").isGreaterThan(0.4f);
    }

    @Test
    void twoThatMeetPassEachOther() {
        CrowdWorld w = new CrowdWorld(NavMeshBuilderTest.build(NavMeshBuilderTest.plane(24f), 0f));
        int one = w.agent(4f, 0f, 12f);
        int two = w.agent(20f, 0f, 12f);
        int standing = w.agent(12f, 0f, 12f);
        w.crowd.setTarget(one, new Vector3(20f, 0f, 12f));
        w.crowd.setTarget(two, new Vector3(4f, 0f, 12f));
        float closest = Float.MAX_VALUE;
        for (int i = 0; i < 60 * 8; i++) {
            w.step();
            closest = Math.min(closest, w.at(one).dst(w.at(two)));
            closest = Math.min(closest, Math.min(w.at(one).dst(w.at(standing)), w.at(two).dst(w.at(standing))));
        }
        assertThat(w.arrived).hasSize(2);
        assertThat(closest).as("two radii are 0.8 m").isGreaterThan(0.7f);
        assertThat(w.crowd.state(standing)).isEqualTo(CrowdState.IDLE);
        assertThat(w.at(standing).dst(12f, w.at(standing).y, 12f)).as("aside at most").isLessThan(1.5f);
    }

    @Test
    void anAgentArrivesTurnsAndStops() {
        CrowdWorld w = new CrowdWorld(NavMeshBuilderTest.build(NavMeshBuilderTest.plane(24f), 0f));
        int agent = w.agent(4f, 0f, 4f);
        assertThat(w.crowd.state(agent)).isEqualTo(CrowdState.IDLE);
        assertThat(w.crowd.setTarget(agent, new Vector3(20f, 0f, 4f))).isTrue();
        assertThat(w.crowd.state(agent)).isEqualTo(CrowdState.MOVING);
        w.run(1f);
        Vector3 v = w.crowd.velocity(agent, new Vector3());
        assertThat(v.x).isBetween(3f, 3.6f);
        assertThat(w.world.get(agent, Transform.class).getForward(new Vector3()).x).as("faces +X").isGreaterThan(0.99f);
        assertThat(w.crowd.nextCorner(agent, v)).isTrue();
        assertThat(v.epsilonEquals(20f, v.y, 4f, 0.01f)).as("%s", v).isTrue();

        assertThat(w.until(agent, CrowdState.ARRIVED, 10f)).isPositive();
        w.run(1f);
        assertThat(w.arrived).containsExactly(new CrowdArrived(agent));
        assertThat(w.at(agent).dst(20f, w.at(agent).y, 4f)).isLessThanOrEqualTo(0.5f);
        assertThat(w.crowd.velocity(agent, v).len()).isLessThan(0.01f);
        assertThat(w.crowd.nextCorner(agent, v)).isFalse();

        // The same target again, or one beside it, is reached already; a far one is not.
        w.crowd.setTarget(agent, new Vector3(20.2f, 0f, 4f));
        assertThat(w.crowd.state(agent)).isEqualTo(CrowdState.ARRIVED);
        w.crowd.setTarget(agent, new Vector3(10f, 0f, 4f));
        w.run(0.5f);
        assertThat(w.crowd.state(agent)).isEqualTo(CrowdState.MOVING);
        w.crowd.stop(agent);
        w.run(1f);
        assertThat(w.crowd.state(agent)).isEqualTo(CrowdState.IDLE);
        assertThat(w.crowd.velocity(agent, v).len()).isLessThan(0.01f);
        assertThat(w.arrived).hasSize(1);
    }

    @Test
    void anAgentIsSteeredByHand() {
        CrowdWorld w = new CrowdWorld(NavMeshBuilderTest.build(NavMeshBuilderTest.plane(24f), 0f));
        int agent = w.agent(12f, 0f, 12f);
        w.crowd.setVelocity(agent, new Vector3(0f, 5f, -20f));
        w.run(2f);
        assertThat(w.crowd.velocity(agent, new Vector3()).z).as("at its top speed").isEqualTo(-3.5f, within(0.05f));
        w.run(3f);
        assertThat(w.at(agent).z).as("before the edge").isBetween(0.2f, 1.5f);
        w.crowd.setVelocity(agent, Vector3.Zero);
        assertThat(w.crowd.state(agent)).isEqualTo(CrowdState.IDLE);
    }

    @Test
    void aTargetThatMovesEachStepIsCaught() {
        CrowdWorld w = new CrowdWorld(doorway());
        int agent = w.agent(5f, 0f, 3f);
        Vector3 target = new Vector3(35f, 0f, 3f);
        float nearest = Float.MAX_VALUE;
        for (int i = 0; i < 60 * 15; i++) {
            target.z = 3f + 14f * Math.min(1f, i / 600f);
            assertThat(w.crowd.setTarget(agent, target)).isTrue();
            w.step();
            nearest = Math.min(nearest, w.at(agent).dst(target));
        }
        assertThat(nearest).isLessThan(0.6f);
        assertThat(w.crowd.state(agent)).isEqualTo(CrowdState.ARRIVED);
        assertThat(w.arrived.size()).as("told a few times at most").isBetween(1, 5);
        assertThat(w.noWay).isEmpty();
    }

    @Test
    void anAgentGoesAsNearAsItCan() {
        NavInput in = NavMeshBuilderTest.plane(24f);
        in.markBox(new BoundingBox(new Vector3(10f, -1f, -1f), new Vector3(14f, 1f, 25f)), NavAreas.WATER);
        CrowdWorld w = new CrowdWorld(NavMeshBuilderTest.build(in, 8f));
        w.crowd.filter(1).excludeAreas = 1 << NavAreas.WATER;
        CrowdAgent dry = new CrowdAgent();
        dry.filter = 1;
        int agent = w.agent(3f, 0f, 3f, dry);
        int swimmer = w.agent(3f, 0f, 20f);
        w.crowd.setTarget(swimmer, new Vector3(20f, 0f, 20f));
        for (Vector3 target : new Vector3[] {new Vector3(20f, 0f, 12f), new Vector3(12f, 0f, 16f)}) {
            w.crowd.setTarget(agent, target);
            w.run(8f);
            assertThat(w.crowd.state(agent)).isEqualTo(CrowdState.NO_WAY);
            assertThat(w.at(agent).dst(10f, w.at(agent).y, target.z)).as("at the bank").isLessThan(1f);
            assertThat(w.crowd.velocity(agent, new Vector3()).len()).isLessThan(0.01f);
        }
        assertThat(w.noWay).as("told once").containsExactly(new CrowdNoWay(agent));
        assertThat(w.arrived).containsExactly(new CrowdArrived(swimmer));

        w.crowd.setTarget(agent, new Vector3(3f, 0f, 3f));
        assertThat(w.until(agent, CrowdState.ARRIVED, 10f)).isPositive();
        w.crowd.setTarget(agent, new Vector3(20f, 0f, 12f));
        w.run(1f);
        assertThat(w.noWay).hasSize(2);
        assertThat(w.crowd.setTarget(agent, new Vector3(100f, 0f, 0f))).as("no mesh there").isFalse();
    }

    @Test
    void anEntityThatGoesTakesItsAgentAlong() {
        CrowdWorld w = new CrowdWorld(NavMeshBuilderTest.build(NavMeshBuilderTest.plane(24f), 0f), 3);
        int[] agents = new int[4];
        for (int i = 0; i < 4; i++) {
            agents[i] = w.agent(4f + i * 2f, 0f, 4f);
        }
        w.step();
        assertThat(w.crowd.size()).isEqualTo(3);
        assertThat(w.crowd.setTarget(agents[3], new Vector3(4f, 0f, 20f))).as("full").isFalse();
        assertThat(w.crowd.state(agents[3])).isEqualTo(CrowdState.IDLE);
        w.world.destroy(agents[0]);
        w.step();
        assertThat(w.crowd.size()).as("the place is taken").isEqualTo(3);
        assertThat(w.crowd.setTarget(agents[3], new Vector3(4f, 0f, 20f))).isTrue();
        w.world.remove(agents[1], CrowdAgent.class);
        w.world.destroy(agents[2]);
        w.step();
        assertThat(w.crowd.size()).isEqualTo(1);
        // A place is free at once, without waiting for the next step.
        for (int i = 0; i < 100; i++) {
            int agent = w.agent(12f, 0f, 12f);
            assertThat(w.crowd.setTarget(agent, new Vector3(20f, 0f, 20f))).isTrue();
            w.world.destroy(agent);
        }
        w.world.clear();
        assertThatThrownBy(() -> w.crowd.state(agents[3])).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void anAgentWaitsForItsTile() {
        NavMeshSettings settings = NavMeshBuilderTest.settings(8f);
        NavInput in = NavMeshBuilderTest.plane(24f);
        NavMeshBuilder builder = new NavMeshBuilder(settings);
        NavMesh mesh = builder.build(in);
        CrowdWorld w = new CrowdWorld(mesh);
        int agent = w.agent(12f, 0f, 12f);
        int off = w.agent(40f, 0f, 12f);
        w.step();
        assertThat(w.crowd.state(off)).isEqualTo(CrowdState.NO_WAY);
        assertThat(w.at(off)).isEqualTo(new Vector3(40f, 0f, 12f));
        assertThat(w.noWay).as("it was sent nowhere").isEmpty();

        w.crowd.setTarget(agent, new Vector3(20f, 0f, 12f));
        w.step();
        Vector3 at = w.at(agent).cpy();
        mesh.removeTile(1, 1);
        w.run(2f);
        assertThat(w.crowd.state(agent)).isEqualTo(CrowdState.NO_WAY);
        assertThat(w.at(agent)).isEqualTo(at);
        assertThat(w.noWay).hasSize(1);
        NavTileData tile = new NavTileData();
        builder.buildTile(in, 1, 1, tile);
        mesh.addTile(tile);
        assertThat(w.until(agent, CrowdState.ARRIVED, 10f)).as("it goes on").isPositive();
    }

    @Test
    void anEntityPutElsewhereFindsItsWayFromThere() {
        CrowdWorld w = new CrowdWorld(doorway());
        int agent = w.agent(5f, 0f, 3f);
        w.crowd.setTarget(agent, new Vector3(35f, 0f, 3f));
        w.run(1f);
        w.world.get(agent, Transform.class).teleport(25f, 0f, 3f);
        float seconds = w.until(agent, CrowdState.ARRIVED, 10f);
        assertThat(seconds).isBetween(2f, 4f);
    }

    @Test
    void misuseIsNamed() {
        NavMesh mesh = NavMeshBuilderTest.build(NavMeshBuilderTest.plane(24f), 0f);
        NavCrowd loose = new NavCrowd(mesh);
        assertThatThrownBy(() -> loose.state(0)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CrowdSystem");
        CrowdWorld w = new CrowdWorld(mesh);
        int plain = w.world.create();
        assertThatThrownBy(() -> w.crowd.setTarget(plain, Vector3.Zero)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("CrowdAgent");
        CrowdAgent wide = new CrowdAgent();
        wide.radius = 0.7f;
        int agent = w.agent(4f, 0f, 4f, wide);
        assertThatThrownBy(() -> w.crowd.stop(agent)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("0.7").hasMessageContaining("0.6");
        assertThatThrownBy(() -> w.crowd.filter(16)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> w.system.setLinkTime(NavLinkKind.JUMP, -1f))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CrowdSystem(new World(true), w.crowd)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void prefabsKnowTheComponentAndTheOverlayShowsTheCrowd() {
        ComponentRegistry registry = new ComponentRegistry();
        NavKit.register(registry);
        assertThat(registry.fields("CrowdAgent")).extracting(FieldInfo::name).contains("radius",
                "height", "maxSpeed", "avoidance", "filter", "mode", "arrivalDistance", "turnRate");

        CrowdWorld w = new CrowdWorld(NavMeshBuilderTest.build(NavMeshBuilderTest.plane(24f), 0f));
        int agent = w.agent(4f, 0f, 4f);
        w.agent(6f, 0f, 6f);
        w.crowd.setTarget(agent, new Vector3(20f, 0f, 20f));
        w.run(0.5f);
        DebugOverlay debug = new DebugOverlay(true, false);
        CrowdDrawing.draw(w.crowd, debug);
        assertThat(debug.segmentCount()).as("hidden").isZero();
        debug.setVisible(true);
        CrowdDrawing.draw(w.crowd, debug);
        assertThat(debug.segmentCount()).as("a polygon, a corner, two velocities, two neighbours")
                .isGreaterThanOrEqualTo(3 + 4 + 2 + 2);
    }
}
