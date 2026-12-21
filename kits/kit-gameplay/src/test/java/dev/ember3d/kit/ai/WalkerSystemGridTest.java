package dev.ember3d.kit.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.navgrid.NavAgent;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.navgrid.PathFinder;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/** Walkers on a grid with heights: F3-086's floor, terrace, pit, block, step and shelf (F3-100, criterion 1). */
class WalkerSystemGridTest {

    private static final Vector3 FLOOR = new Vector3(1f, 0f, 1f);
    private static final Vector3 TERRACE = new Vector3(10f, 2f, 10f);
    private static final Vector3 PIT = new Vector3(-12f, -4f, 8f);
    private static final Vector3 SHELF = new Vector3(4f, 1.2f, -16f);

    private final NavGrid grid = grid();
    private final GridNavBackend backend = new GridNavBackend(new PathFinder(grid));
    private final WalkerWorld w = new WalkerWorld(backend, (x, z, out) -> {
        if (Math.abs(x) < 20f && Math.abs(z) < 20f) {
            out.add(height(x, z));
        }
    });

    private static float height(float x, float z) {
        if (in(x, z, 4, 18, 4, 18)) {
            return 2f;
        }
        if (in(x, z, 8, 11, -2, 4)) {
            return (z + 2f) / 3f;
        }
        if (in(x, z, -2, 4, 12, 15)) {
            return (x + 2f) / 3f;
        }
        if (in(x, z, -20, 0, 4.5f, 11.5f)) {
            return Math.max(-4f, x * 0.4f);
        }
        if (in(x, z, -16, -10, -16, -10)) {
            return 3.5f;
        }
        return in(x, z, 2, 6, -18, -14) ? 1.2f : 0f;
    }

    private static boolean in(float x, float z, float x0, float x1, float z0, float z1) {
        return x >= x0 && x < x1 && z >= z0 && z < z1;
    }

    private static NavGrid grid() {
        NavGrid grid = new NavGrid(80, 80, 0.5f, -20f, -20f);
        grid.enableHeights();
        for (int z = 0; z < 80; z++) {
            for (int x = 0; x < 80; x++) {
                grid.setHeight(x, z, height(grid.centerX(x), grid.centerZ(z)));
            }
        }
        grid.openByHeights(new NavAgent(), 0, 0, 79, 79);
        return grid;
    }

    private static NavAgent jumper() {
        NavAgent agent = new NavAgent();
        agent.jumpHeight = 1.3f;
        return agent;
    }

    @Test
    void oneBrainPatrolsHuntsAndGivesUp() {
        int guard = w.walker(1f, 0f, 1f);
        Senses senses = w.world.add(guard, new Senses());
        w.world.add(guard, new Brain()).state = "patrol";
        w.brains.state("patrol", Brains.patrol(0.5f, "hunt", TERRACE, PIT)).state("hunt", Brains.hunt("patrol"));

        assertThat(w.until(guard, Walker.State.ARRIVED, 20f)).isPositive();
        assertThat(w.at(guard).dst(TERRACE)).isLessThan(0.7f);
        w.until(guard, Walker.State.WALKING, 1f);
        assertThat(w.until(guard, Walker.State.ARRIVED, 30f)).isPositive();
        assertThat(w.at(guard).dst(PIT)).isLessThan(0.7f);

        int thief = w.world.create();
        Transform run = w.world.add(thief, new Transform());
        run.teleport(1f, 0f, -5f);
        senses.target = thief;
        senses.aware = true;
        for (int i = 0; i < 60 * 12; i++) {
            run.position.set(1f + 6f * (float) Math.sin(i * 0.005f), 0f, -5f);
            w.step();
        }
        assertThat(w.world.get(guard, Brain.class).state).isEqualTo("hunt");
        assertThat(w.at(guard).dst(run.position)).as("behind it").isLessThan(1.5f);

        senses.aware = false;
        senses.target = World.NONE;
        w.step();
        assertThat(w.world.get(guard, Brain.class).state).isEqualTo("patrol");
        assertThat(w.until(guard, Walker.State.ARRIVED, 30f)).isPositive();
        assertThat(w.at(guard).dst(PIT)).as("where its round was").isLessThan(0.7f);
    }

    @Test
    void itJumpsUpAndDropsDown() {
        backend.setAgent(1, jumper());
        int e = w.walker(4f, 0f, -10f);
        w.of(e).goTo(SHELF);
        assertThat(w.until(e, Walker.State.NO_WAY, 1f)).as("kind 0 jumps 1 m").isPositive();
        w.of(e).stop();
        w.step();
        w.of(e).kind = 1;
        w.of(e).goTo(SHELF);
        boolean jumped = false;
        for (int i = 0; i < 600 && w.of(e).state != Walker.State.ARRIVED; i++) {
            w.step();
            jumped |= w.of(e).at == WayKind.JUMP && w.at(e).y > 1.3f;
        }
        assertThat(w.at(e).dst(SHELF)).isLessThan(0.7f);
        assertThat(jumped).isTrue();
        w.of(e).goTo(new Vector3(4f, 0f, -10f));
        assertThat(w.until(e, Walker.State.ARRIVED, 10f)).isPositive();
        assertThat(w.at(e).y).isZero();
        assertThat(w.links).as("the game has nothing to do").isEmpty();
    }

    @Test
    void withoutAWayItStandsAndWalksWhenThereIsOne() {
        for (int x = 0; x < 80; x++) {
            grid.setWalkable(x, 30, false);   // z -5
        }
        int e = w.walker(1f, 0f, 1f);
        w.of(e).goTo(new Vector3(1f, 0f, -12f));
        assertThat(w.until(e, Walker.State.NO_WAY, 1f)).isPositive();
        for (int i = 0; i < 120; i++) {
            w.step();
        }
        assertThat(w.at(e).dst(FLOOR)).isLessThan(0.01f);
        grid.setWalkable(42, 30, true);
        assertThat(w.until(e, Walker.State.WALKING, 0.6f)).as("within the time between searches").isPositive();
        assertThat(w.until(e, Walker.State.ARRIVED, 10f)).isPositive();

        w.of(e).stop();
        w.step();
        assertThat(w.of(e).state).isEqualTo(Walker.State.IDLE);
        assertThat(w.world.get(e, dev.ember3d.kit.common.Intent.class).moveX).isZero();
    }

    @Test
    void wanderersStayAroundTheirHome() {
        int e = w.walker(10f, 0f, -10f);
        w.world.add(e, new Brain()).state = "wander";
        w.brains.state("wander", Brains.wander(backend, 5f, 0.1f, 3L, null));
        int arrivals = 0;
        Walker.State before = Walker.State.IDLE;
        for (int i = 0; i < 60 * 30; i++) {
            w.step();
            assertThat(w.at(e).dst(10f, 0f, -10f)).isLessThan(6f);
            arrivals += w.of(e).state == Walker.State.ARRIVED && before != Walker.State.ARRIVED ? 1 : 0;
            before = w.of(e).state;
        }
        assertThat(arrivals).isGreaterThan(5);
    }

    @Test
    void theBackendAnswersWhatIsAskedOfIt() {
        Vector3 out = new Vector3();
        assertThat(backend.walkableStraight(FLOOR, new Vector3(1f, 0f, -18f), 0)).isTrue();
        assertThat(backend.walkableStraight(FLOOR, TERRACE, 0)).as("its edge").isFalse();
        assertThat(backend.walkableStraight(new Vector3(9.5f, 0f, -5f), new Vector3(9.5f, 2f, 10f), 0)).as("the ramp")
                .isTrue();
        assertThat(backend.walkableStraight(new Vector3(19.7f, 0f, 0f), new Vector3(25f, 0f, 0f), 0)).isFalse();
        assertThat(backend.nearestWalkable(new Vector3(-21f, 0f, 0f), 0, out)).isTrue();
        assertThat(out.x).isEqualTo(-19.75f);
        assertThat(backend.nearestWalkable(new Vector3(-23f, 0f, 0f), 0, out)).isFalse();
        RandomXS128 random = new RandomXS128(1L);
        for (int i = 0; i < 100; i++) {
            assertThat(backend.randomWalkable(TERRACE, 4f, 0, random, out)).isTrue();
            assertThat(out.dst(TERRACE)).isLessThanOrEqualTo(4.01f);
        }

        Way way = new Way(3);
        assertThat(backend.findWay(FLOOR, TERRACE, 7, way)).as("an unknown kind goes as 0").isTrue();
        assertThat(way.size()).isLessThanOrEqualTo(3);
        Way whole = new Way();
        assertThat(backend.findWay(FLOOR, TERRACE, 0, whole)).isTrue();
        assertThat(whole.partial()).isFalse();
        assertThat(way.partial()).isEqualTo(whole.size() > 3);
        assertThat(whole.kind(0)).isEqualTo(WayKind.WALK);
        assertThat(whole.point(whole.size() - 1, out).dst(TERRACE)).isLessThan(0.5f);
        assertThatThrownBy(() -> whole.point(whole.size(), out)).isInstanceOf(IndexOutOfBoundsException.class);
        assertThatThrownBy(() -> new Way(1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aWalkerWithoutAnIntentIsNamed() {
        int e = w.world.create();
        w.world.setName(e, "guard");
        w.world.add(e, new Transform());
        w.world.add(e, new Walker());
        assertThatThrownBy(w::step).hasStackTraceContaining("\"guard\" has a Walker but no Intent");
    }

    /** Counts and remembers searches. */
    private static final class Counting implements NavBackend {
        final NavBackend of;
        int thisStep;
        int most;
        int all;

        Counting(NavBackend of) {
            this.of = of;
        }

        void next() {
            most = Math.max(most, thisStep);
            thisStep = 0;
        }

        @Override
        public boolean findWay(Vector3 from, Vector3 to, int kind, Way out) {
            thisStep++;
            all++;
            return of.findWay(from, to, kind, out);
        }

        @Override
        public boolean nearestWalkable(Vector3 point, int kind, Vector3 out) {
            return of.nearestWalkable(point, kind, out);
        }

        @Override
        public boolean walkableStraight(Vector3 from, Vector3 to, int kind) {
            return of.walkableStraight(from, to, kind);
        }

        @Override
        public boolean randomWalkable(Vector3 around, float radius, int kind, RandomXS128 random, Vector3 out) {
            return of.randomWalkable(around, radius, kind, random, out);
        }

        @Override
        public int version() {
            return of.version();
        }
    }

    /** Also that 24 walkers after a moving target allocate nothing. Desktop JVM only (test code). */
    @Test
    void searchesAreSpreadAndNothingIsAllocated() {
        Counting counting = new Counting(backend);
        WalkerWorld many = new WalkerWorld(counting, (x, z, out) -> out.add(0f));
        int prey = many.world.create();
        Vector3 run = many.world.add(prey, new Transform()).position;
        int[] all = new int[24];
        for (int i = 0; i < all.length; i++) {
            all[i] = many.walker(-15f + i, 0f, -5f);
            many.of(all[i]).follow(prey);
        }
        many.step();
        many.step();
        counting.next();
        assertThat(counting.all).isEqualTo(8);

        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long[] allocated = new long[6];   // a thousand steps each; the first ones warm up
        int before = 0;
        for (int i = 0; i < 6_000; i++) {
            run.set(6f * (float) Math.sin(i * 0.004f), 0f, -3f + 4f * (float) Math.cos(i * 0.004f));
            if (i == 5_000) {
                before = counting.all;
            }
            long start = threads.getThreadAllocatedBytes(id);
            many.step();
            allocated[i / 1_000] += threads.getThreadAllocatedBytes(id) - start;
            counting.next();
        }
        assertThat(counting.most).isLessThanOrEqualTo(8);   // the first two steps count as one
        assertThat(counting.all - before).as("at most one each half second").isLessThanOrEqualTo(24 * 35);
        // The JVM itself allocates a little now and then, so one clean round of the last three is enough.
        assertThat(Math.min(allocated[3], Math.min(allocated[4], allocated[5]))).as("bytes allocated over 1,000 steps")
                .isZero();
        for (int e : all) {
            assertThat(many.at(e).dst(run)).isLessThan(3f);
        }
    }
}
