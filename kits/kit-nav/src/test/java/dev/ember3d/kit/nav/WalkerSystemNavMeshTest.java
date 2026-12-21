package dev.ember3d.kit.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.Brains;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.kit.ai.Way;
import dev.ember3d.nav.CrowdAgent;
import dev.ember3d.nav.NavCrowd;
import dev.ember3d.nav.NavMesh;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The brain of kit.ai's WalkerSystemGridTest on F3-095's test level, alone and in a crowd (F3-100, criterion 1). */
class WalkerSystemNavMeshTest {

    private static final Vector3 START = new Vector3(8f, 0f, 26f);
    private static final Vector3 BRIDGE = new Vector3(8f, 4f, 17f);
    private static final Vector3 UNDER = new Vector3(8f, 0f, 17f);
    private static final Vector3 PLATFORM = new Vector3(-12f, 3f, -8f);
    /** On top of the block that nothing leads to. */
    private static final Vector3 TOP = new Vector3(28f, 3f, -9f);

    private final MeshLevel level = MeshLevel.test();
    private final NavMesh mesh = level.build();
    private final MeshWalkers w = new MeshWalkers(mesh, level);

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void oneBrainPatrolsHuntsAndGivesUp(boolean inCrowd) {
        int guard = w.walker(START, inCrowd);
        Senses senses = w.world.add(guard, new Senses());
        w.world.add(guard, new Brain()).state = "patrol";
        w.brains.state("patrol", Brains.patrol(0.5f, "hunt", BRIDGE, UNDER, PLATFORM))
                .state("hunt", Brains.hunt("patrol"));

        for (Vector3 point : new Vector3[] {BRIDGE, UNDER, PLATFORM}) {
            assertThat(w.until(guard, Walker.State.ARRIVED, 40f)).as("%s from %s", point, w.at(guard)).isPositive();
            assertThat(w.at(guard).dst(point)).isLessThan(0.8f);
            w.until(guard, Walker.State.WALKING, 1f);
        }

        int thief = w.world.create();
        Transform run = w.world.add(thief, new Transform());
        run.teleport(0f, 0f, 5f);
        senses.target = thief;
        senses.aware = true;
        for (int i = 0; i < 60 * 15; i++) {
            run.position.set(6f * (float) Math.sin(i * 0.005f), 0f, 5f);
            w.step();
        }
        assertThat(w.world.get(guard, Brain.class).state).isEqualTo("hunt");
        assertThat(w.at(guard).dst(run.position)).as("behind it").isLessThan(1.8f);

        senses.aware = false;
        senses.target = World.NONE;
        w.step();
        assertThat(w.world.get(guard, Brain.class).state).isEqualTo("patrol");
        assertThat(w.until(guard, Walker.State.ARRIVED, 40f)).isPositive();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void withoutAWayItGoesNearAndStandsAndWalksWhenThereIsOne(boolean inCrowd) {
        int e = w.walker(new Vector3(28f, 0f, 0f), inCrowd);
        w.of(e).goTo(TOP);
        for (int i = 0; i < 300; i++) {
            w.step();
        }
        assertThat(w.of(e).state).isEqualTo(Walker.State.NO_WAY);
        Vector3 there = w.at(e).cpy();
        assertThat(there.dst(24.2f, 0f, -9f)).as("as near as it gets, at %s", there).isLessThan(1.5f);
        for (int i = 0; i < 180; i++) {
            w.step();
        }
        assertThat(w.at(e).dst(there)).isLessThan(0.05f);
        w.of(e).goTo(new Vector3(20f, 0f, 0f));
        assertThat(w.until(e, Walker.State.ARRIVED, 15f)).isPositive();

        // The bridge is up: no way, until it is down again.
        BoundingBox deck = new BoundingBox(new Vector3(0f, 3f, 13f), new Vector3(16f, 5f, 21f));
        mesh.setEnabled(deck, false);
        w.of(e).goTo(BRIDGE);
        for (int i = 0; i < 60 * 15; i++) {
            w.step();
        }
        assertThat(w.of(e).state).isNotEqualTo(Walker.State.ARRIVED);
        mesh.setEnabled(deck, true);
        assertThat(w.until(e, Walker.State.ARRIVED, 20f)).as("%s", w.at(e)).isPositive();

        w.of(e).goTo(START);
        w.step();
        w.of(e).stop();
        for (int i = 0; i < 60; i++) {
            w.step();
        }
        there.set(w.at(e));
        for (int i = 0; i < 60; i++) {
            w.step();
        }
        assertThat(w.at(e)).isEqualTo(there);
        assertThat(w.of(e).state).isEqualTo(Walker.State.IDLE);
    }

    @Test
    void theBackendAnswersWhatIsAskedOfIt() {
        Way way = new Way();
        Vector3 out = new Vector3();
        assertThat(w.nav.findWay(UNDER, BRIDGE, 99, way)).as("an unknown kind goes as 0").isTrue();
        assertThat(way.partial()).isFalse();
        assertThat(way.point(0, out).dst(UNDER)).isLessThan(0.3f);
        assertThat(way.point(way.size() - 1, out).dst(BRIDGE)).isLessThan(0.3f);
        assertThat(w.nav.findWay(UNDER, TOP, 0, way)).isTrue();
        assertThat(way.partial()).isTrue();
        assertThat(w.nav.findWay(UNDER, new Vector3(100f, 0f, 0f), 0, way)).isFalse();
        assertThat(way.size()).isZero();

        assertThat(w.nav.walkableStraight(START, UNDER, 0)).isTrue();
        assertThat(w.nav.walkableStraight(START, BRIDGE, 0)).as("another floor").isFalse();
        assertThat(w.nav.walkableStraight(new Vector3(28f, 0f, 0f), new Vector3(28f, 0f, -15f), 0)).isFalse();
        assertThat(w.nav.nearestWalkable(new Vector3(24.8f, 0f, -9f), 0, out)).isTrue();
        RandomXS128 random = new RandomXS128(1L);
        for (int i = 0; i < 50; i++) {
            assertThat(w.nav.randomWalkable(BRIDGE, 3f, 0, random, out)).isTrue();
            assertThat(out.dst(BRIDGE)).isLessThan(3.2f);
        }
        assertThatThrownBy(() -> w.nav.filter(16)).hasMessageContaining("Kind 16 is not one of 0 to 15");
        assertThat(w.nav.filter(3)).isSameAs(w.nav.crowd().filter(3));
        NavMeshBackend alone = new NavMeshBackend(mesh, 512);
        assertThat(alone.crowd()).isNull();
        assertThatThrownBy(() -> new CrowdWalkerSystem(w.world, alone, w.events)).hasMessageContaining("no crowd");
    }

    @Test
    void aCrowdAgentThatMovesItselfIsNamed() {
        int e = w.walker(START, true);
        w.world.setName(e, "guard");
        w.world.get(e, CrowdAgent.class).mode = CrowdAgent.Mode.MOVE_ENTITY;
        assertThatThrownBy(w::step).hasStackTraceContaining("\"guard\" has a Walker and a CrowdAgent in MOVE_ENTITY");
        assertThat(NavMeshBackend.KINDS).isEqualTo(NavCrowd.FILTERS);
    }
}
