package dev.ember3d.demo.navmesh;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.Walker;
import dev.ember3d.nav.NavCornerKind;
import dev.ember3d.nav.NavFilter;
import dev.ember3d.nav.NavMeshPath;
import dev.ember3d.nav.NavPoint;
import dev.ember3d.nav.NavQuery;
import dev.ember3d.testing.Workers;
import java.util.BitSet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The level "Tower" and all that walks in it (F3-101, criterion 1), without a window. */
class TowerPathsTest {

    private HeadlessDemo demo;
    private TowerLevel tower;
    private NavQuery query;
    private final NavFilter filter = TowerLevel.prices(new NavFilter());
    private final NavMeshPath path = new NavMeshPath();
    private final Vector3 at = new Vector3();

    @BeforeEach
    void load() throws Exception {
        demo = new HeadlessDemo();
        tower = new TowerLevel(demo.world, demo.assets, demo.prefabs);
        query = new NavQuery(tower.mesh);
    }

    @AfterEach
    void close() {
        tower.dispose();
        demo.close();
    }

    private boolean way(Vector3 from, Vector3 to) {
        return query.findPath(from, to, filter, path) && !path.partial();
    }

    private boolean over(NavCornerKind kind) {
        for (int i = 0; i < path.size(); i++) {
            if (path.kind(i) == kind) {
                return true;
            }
        }
        return false;
    }

    @Test
    void theBakedMeshIsOfThisLevel() {
        assertThat(tower.baked).as("run make_level.py, then bakeNavMeshes -Pgame=demo-navmesh").isTrue();
    }

    @Test
    void everyPlaceHasTheWayItShouldHave() {
        Vector3 start = TowerLevel.START;
        assertThat(way(start, TowerLevel.HALL)).as("into the building").isTrue();
        assertThat(way(start, TowerLevel.UPPER_FLOOR)).as("up the stair").isTrue();
        assertThat(over(NavCornerKind.LADDER)).isFalse();
        assertThat(way(start, TowerLevel.TOWER_TOP)).as("up the ladder").isTrue();
        assertThat(over(NavCornerKind.LADDER)).isTrue();
        assertThat(way(TowerLevel.TOWER_TOP, start)).as("down the ladder").isTrue();
        assertThat(way(start, TowerLevel.HIGH_LEDGE)).as("up the slope of 40 degrees").isFalse();

        Vector3 below = new Vector3(29.5f, 0f, -4f);
        assertThat(way(TowerLevel.LOW_LEDGE, below)).isTrue();
        assertThat(over(NavCornerKind.DROP)).as("down the ledge").isTrue();
        assertThat(way(below, TowerLevel.LOW_LEDGE)).as("up its ramp").isTrue();
        assertThat(over(NavCornerKind.DROP)).isFalse();

        Vector3 west = new Vector3(0f, 0f, 20.5f);
        Vector3 east = new Vector3(42f, 0f, 20.5f);
        assertThat(way(west, TowerLevel.ON_BRIDGE)).as("onto the bridge").isTrue();
        assertThat(path.length()).isLessThan(26f);
        assertThat(highest()).isGreaterThan(3.5f);
        assertThat(way(TowerLevel.ON_BRIDGE, east)).as("off it on the steeper side").isTrue();
        assertThat(path.length()).isLessThan(21f);
        assertThat(way(new Vector3(24f, 0f, 10f), new Vector3(24f, 0f, 30f))).isTrue();
        assertThat(path.length()).as("under the bridge").isLessThan(20.5f);
    }

    private float highest() {
        float y = 0f;
        for (int i = 0; i < path.size(); i++) {
            y = Math.max(y, path.corner(i, at).y);
        }
        return y;
    }

    @Test
    void waterIsGoneRoundOrWadedAndDeepWaterClosed() {
        Vector3 north = new Vector3(-27f, 0f, 12f);
        Vector3 south = new Vector3(-27f, 0f, 28f);
        assertThat(way(north, south)).isTrue();
        assertThat(path.length()).as("round the shallow pool").isGreaterThan(19f);
        assertThat(way(north, new Vector3(-27f, 0f, 20f))).as("into the shallow pool").isTrue();
        assertThat(way(north, new Vector3(-29f, 0f, 38f))).as("into the deep one").isFalse();
    }

    @Test
    void doorsOpenAndCloseTheWay() {
        DoorSwitch doors = new DoorSwitch(demo.world, tower);
        Vector3 outside = new Vector3(-12f, 0f, -22f);
        assertThat(way(outside, TowerLevel.HALL)).isTrue();
        float round = path.length();
        assertThat(doors.use(outside)).isTrue();
        assertThat(doors.isOpen(DoorSwitch.HOUSE)).isTrue();
        assertThat(way(outside, TowerLevel.HALL)).isTrue();
        assertThat(path.length()).as("through the door").isLessThan(12f).isLessThan(round - 8f);
        assertThat(doors.use(new Vector3(40f, 0f, 40f))).as("no door here").isFalse();
        doors.set(DoorSwitch.YARD, false);
        assertThat(way(new Vector3(0f, 0f, 5f), new Vector3(0f, 0f, 12f))).isTrue();
        assertThat(path.length()).as("round the yard's shut door").isGreaterThan(25f);
    }

    @Test
    void everyGuardWalksItsWholeRound() {
        TowerPlay play = play();
        demo.world.get(play.player, Transform.class).teleport(46f, 0f, 46f);
        Vector3[][] rounds = {
            {new Vector3(-9f, 0f, -11f), new Vector3(9f, 0f, -11f), new Vector3(9f, 0f, 5f), new Vector3(-9f, 0f, 5f)},
            {TowerLevel.UPPER_FLOOR, new Vector3(-33f, 3.4f, -31f), TowerLevel.HALL},
            {new Vector3(2f, 0f, 30f), TowerLevel.ON_BRIDGE, new Vector3(41f, 0f, 20.5f)},
            {TowerLevel.LOW_LEDGE, new Vector3(29f, 0f, -4f), new Vector3(46f, 0f, -12f)},
            {TowerLevel.TOWER_TOP, new Vector3(14f, 0f, -24f), new Vector3(-4f, 0f, -24f)},
            {new Vector3(-44f, 0f, 6f), new Vector3(-15f, 0f, 20f), new Vector3(-27f, 0f, 29f)}};
        BitSet[] seen = new BitSet[TowerPlay.GUARDS];
        for (int g = 0; g < seen.length; g++) {
            seen[g] = new BitSet();
        }
        int missing = TowerPlay.GUARDS;
        for (int step = 0; step < 120 * 60 && missing > 0; step++) {
            demo.step();
            missing = 0;
            for (int g = 0; g < seen.length; g++) {
                Vector3 p = demo.world.get(play.guards.get(g), Transform.class).position;
                for (int k = 0; k < rounds[g].length; k++) {
                    if (p.dst(rounds[g][k]) < 1.3f) {
                        seen[g].set(k);
                    }
                }
                missing += seen[g].cardinality() == rounds[g].length ? 0 : 1;
            }
        }
        for (int g = 0; g < seen.length; g++) {
            Walker w = demo.world.get(play.guards.get(g), Walker.class);
            assertThat(seen[g].cardinality()).as("points guard %s came to: %s; it is at %s, %s to %s, on %s", g,
                    seen[g],
                    demo.world.get(play.guards.get(g), Transform.class).position, w.state, w.target, w.at)
                    .isEqualTo(rounds[g].length);
        }
    }

    private TowerPlay play() {
        return new TowerPlay(demo.world, demo.events, demo.prefabs, tower, null, null, null);
    }

    @Test
    void guardsFollowThePlayerAndGiveUp() {
        TowerPlay play = play();
        demo.world.get(play.player, Transform.class).teleport(0f, 0f, 0f);   // in the courtyard with guard 0
        int step = 0;
        while (play.hunting(demo.world) == 0 && step++ < 20 * 60) {
            demo.step();
        }
        assertThat(play.hunting(demo.world)).isPositive();
        int guard = play.guards.get(0);
        for (step = 0; step < 12 * 60 && far(guard, play.player) > 1.5f; step++) {
            demo.step();
        }
        assertThat(far(guard, play.player)).as("it comes to the player").isLessThan(1.5f);
        demo.world.get(play.player, Transform.class).teleport(46f, 0f, 46f);
        for (step = 0; step < 6 * 60; step++) {
            demo.step();
        }
        assertThat(demo.world.get(guard, Brain.class).state).as("given up").isEqualTo("patrol 0");
    }

    private float far(int a, int b) {
        return demo.world.get(a, Transform.class).position.dst(demo.world.get(b, Transform.class).position);
    }

    @Test
    void aPushedCrateMovesInTheMesh() throws Exception {
        TowerPlay play = play();
        Vector3 crate = demo.world.get(play.crates.get(3), Transform.class).position;
        settle(play);
        assertThat(onMesh(crate)).as("under the crate").isFalse();
        Vector3 old = new Vector3(crate);
        for (int i = 0; i < 240; i++) {
            demo.step();
            play.push.update(new Vector3(crate.x - 1.2f, 0f, crate.z), 1f, 0f, HeadlessDemo.STEP);
        }
        assertThat(crate.x).as("pushed").isGreaterThan(old.x + 3f);
        settle(play);
        assertThat(onMesh(old)).as("free again").isTrue();
        assertThat(onMesh(crate)).as("under the crate").isFalse();
    }

    private void settle(TowerPlay play) throws InterruptedException {
        Workers.first();
        for (int i = 0; i < 20_000 && (i < 5 || play.obstacles.dirtyTiles() > 0); i++) {
            demo.step();
            Thread.sleep(1);
        }
        assertThat(play.obstacles.dirtyTiles()).isZero();
    }

    private boolean onMesh(Vector3 p) {
        NavPoint point = new NavPoint();
        return query.nearest(p, new Vector3(0.1f, 0.6f, 0.1f), filter, point) && point.position.dst(p) < 0.5f
                && Math.hypot(point.position.x - p.x, point.position.z - p.z) < 0.1f;
    }
}
