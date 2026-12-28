package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.core.Phase;
import dev.ember3d.core.Time;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.FieldInfo;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.testing.Workers;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Obstacles that come, go and move (F3-098, criterion 1). */
class MeshObstacleSystemTest {

    private static final float FRAME = 1f / 60f;
    /** Only its delta and that it is not paused are asked for. */
    static final Time TIME = (Time) Proxy.newProxyInstance(Time.class.getClassLoader(),
            new Class<?>[] {Time.class}, (proxy, method, args) ->
                    method.getReturnType() == boolean.class ? (Object) false : (Object) FRAME);

    private final TwoGaps level = new TwoGaps();
    private final NavMesh mesh = level.buildByTile();
    private final byte[] empty = NavMeshBytes.write(mesh);
    private final NavBuilds builds = new NavBuilds(level.settings);
    private final World world = new World(true);
    private final DefaultEventBus events = new DefaultEventBus(true);
    private final MeshObstacleSystem system = new MeshObstacleSystem(world, mesh, level, builds, events);

    MeshObstacleSystemTest() {
        world.addSystem(system);
    }

    @AfterEach
    void stop() {
        builds.dispose();
    }

    private void frame() {
        world.runPhase(Phase.UPDATE, TIME);
    }

    /** Real frames until every obstacle is in the mesh; the seconds that took. */
    private float settle() throws InterruptedException {
        Workers.first();
        long start = System.nanoTime();
        do {
            frame();
            Thread.sleep(8);
            assertThat(System.nanoTime() - start).isLessThan(20_000_000_000L);
        } while (system.dirtyTiles() > 0);
        return (System.nanoTime() - start) / 1e9f;
    }

    private int box(float x, float y, float z, float halfX, float halfY, float halfZ) {
        MeshObstacle obstacle = new MeshObstacle();
        obstacle.shape = MeshObstacle.Shape.BOX;
        obstacle.halfSize.set(halfX, halfY, halfZ);
        int entity = world.create();
        world.add(entity, new Transform()).teleport(x, y, z);
        world.add(entity, obstacle);
        return entity;
    }

    @Test
    @Tag("timing")
    void aBoxIsInTheMeshInTime() throws InterruptedException {
        float best = Float.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
            int crate = box(24.5f, 1f, 10f, 0.5f, 1f, 1.9f);
            best = Math.min(best, settle());
            world.destroy(crate);
            settle();
        }
        System.out.printf("F3-098: an obstacle is in the mesh after %.3f s, tiles of 16 m%n", best);
        assertThat(best).isLessThan(0.5f);
    }

    @Test
    void aBoxInTheGapSendsPathsRoundUntilItIsGone() throws InterruptedException {
        assertThat(TwoGaps.way(mesh, TwoGaps.WEST, TwoGaps.EAST)).isBetween(19.9f, 21f);
        int[] told = {0};
        events.onGlobal(NavTilesChanged.class, e -> told[0] += e.tiles().size);
        int crate = box(24.5f, 1f, 10f, 0.5f, 1f, 1.9f);
        settle();
        assertThat(TwoGaps.on(mesh, 24.5f, 0f, 10f)).isFalse();
        assertThat(TwoGaps.way(mesh, TwoGaps.WEST, TwoGaps.EAST)).isGreaterThan(50f);
        assertThat(told[0]).isPositive();

        world.destroy(crate);
        settle();
        assertThat(NavMeshBytes.write(mesh)).as("as if it had never been").isEqualTo(empty);
        assertThat(TwoGaps.way(mesh, TwoGaps.WEST, TwoGaps.EAST)).isBetween(19.9f, 21f);
    }

    @Test
    void theAgentsRadiusIsKeptFromIt() throws InterruptedException {
        MeshObstacle barrel = new MeshObstacle();
        barrel.radius = 1f;
        barrel.offset.set(0f, 0.5f, 0f);
        int entity = world.create();
        world.add(entity, new Transform()).teleport(8f, 0f, 8f);
        world.add(entity, barrel);
        box(8f, 0.5f, 24f, 2f, 0.5f, 1f);
        settle();
        for (int degrees = 0; degrees < 360; degrees += 15) {
            float x = (float) Math.cos(Math.toRadians(degrees));
            float z = (float) Math.sin(Math.toRadians(degrees));
            assertThat(TwoGaps.on(mesh, 8f + 1.1f * x, 0f, 8f + 1.1f * z)).as("%s degrees", degrees).isFalse();
            assertThat(TwoGaps.on(mesh, 8f + 2f * x, 0f, 8f + 2f * z)).as("%s degrees", degrees).isTrue();
        }
        assertThat(TwoGaps.on(mesh, 10.15f, 0f, 24f)).isFalse();
        assertThat(TwoGaps.on(mesh, 10.9f, 0f, 24f)).isTrue();
        assertThat(TwoGaps.on(mesh, 8f, 0f, 25.15f)).isFalse();
        assertThat(TwoGaps.on(mesh, 8f, 0f, 25.9f)).isTrue();
    }

    @Test
    void itLiesAsItIsTurned() throws InterruptedException {
        int plank = box(8f, 0.5f, 8f, 0.3f, 0.5f, 3f);
        world.get(plank, Transform.class).setRotation(90f, 0f, 0f);
        // A post that has fallen over along X.
        int post = box(8f, 0.3f, 24f, 0.3f, 3f, 0.3f);
        world.get(post, Transform.class).setRotation(0f, 0f, 90f);
        settle();
        for (float z : new float[] {8f, 24f}) {
            assertThat(TwoGaps.on(mesh, 10.8f, 0f, z)).isFalse();
            assertThat(TwoGaps.on(mesh, 5.2f, 0f, z)).isFalse();
            assertThat(TwoGaps.on(mesh, 8f, 0f, z + 2f)).isTrue();
        }
    }

    @Test
    void aSmallMoveIsLetPass() throws InterruptedException {
        int crate = box(8f, 0.5f, 8f, 0.5f, 0.5f, 0.5f);
        settle();
        int asked = level.asked.size;
        Transform t = world.get(crate, Transform.class);
        t.position.x += 0.45f;
        t.setRotation(12f, 0f, 0f);
        frame();
        assertThat(system.dirtyTiles()).isZero();
        t.setRotation(20f, 0f, 0f);
        frame();
        assertThat(system.dirtyTiles()).isPositive();
        settle();
        assertThat(level.asked.size).isEqualTo(asked + 1);
        t.position.x += 0.6f;
        frame();
        assertThat(system.dirtyTiles()).isPositive();
        settle();
        world.get(crate, MeshObstacle.class).halfSize.x = 1f;
        frame();
        assertThat(system.dirtyTiles()).isPositive();
        settle();
        world.remove(crate, MeshObstacle.class);
        settle();
        assertThat(NavMeshBytes.write(mesh)).isEqualTo(empty);
    }

    @Test
    void whatMovesWhileItsTileIsBuiltEndsWhereItIs() throws InterruptedException {
        int crate = box(4f, 0.5f, 8f, 0.5f, 0.5f, 0.5f);
        Transform t = world.get(crate, Transform.class);
        for (int i = 0; i < 40; i++) {
            t.position.x += 1f;
            frame();
            Thread.sleep(3);
        }
        settle();
        byte[] moved = NavMeshBytes.write(mesh);
        assertThat(TwoGaps.on(mesh, 44f, 0f, 8f)).isFalse();
        world.destroy(crate);
        settle();
        assertThat(NavMeshBytes.write(mesh)).isEqualTo(empty);
        box(44f, 0.5f, 8f, 0.5f, 0.5f, 0.5f);
        settle();
        assertThat(NavMeshBytes.write(mesh)).isEqualTo(moved);
    }

    @Test
    void onlySoManyTilesASecondAreAskedFor() throws InterruptedException {
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                box(x * 16f + 6f, 0.5f, z * 16f + 6f, 0.5f, 0.5f, 0.5f);
            }
        }
        for (int i = 0; i < 30; i++) {
            frame();
            Thread.sleep(2);
        }
        assertThat(level.asked.size).as("in half a second, 8 a second").isBetween(3, 6);
        settle();
        assertThat(level.asked.size).isEqualTo(9);
        assertThat(Arrays.stream(level.asked.toArray()).distinct().count()).isEqualTo(9L);
    }

    @Test
    void theBridgeIsFreeWhenTheRoadIsBlocked() throws InterruptedException {
        TwoGaps bridge = new TwoGaps(TestLevel.build());
        NavMesh over = bridge.build();
        World other = new World(true);
        NavBuilds own = new NavBuilds(bridge.settings);
        try {
            MeshObstacleSystem obstacles = new MeshObstacleSystem(other, over, bridge, own);
            other.addSystem(obstacles);
            int crate = other.create();
            other.add(crate, new Transform()).teleport(8f, 0.75f, 17f);
            MeshObstacle o = other.add(crate, new MeshObstacle());
            o.radius = 1f;
            o.height = 1.5f;
            for (int i = 0; i < 20_000 && (i == 0 || obstacles.dirtyTiles() > 0); i++) {
                other.runPhase(Phase.UPDATE, TIME);
                Thread.sleep(2);
            }
            assertThat(TwoGaps.on(over, 8f, 0f, 17f)).isFalse();
            assertThat(TwoGaps.on(over, 8f, 4f, 17f)).isTrue();
        } finally {
            own.dispose();
        }
    }

    @Test
    void streamedTilesComeWithTheirObstacles() throws InterruptedException {
        NavMesh streamed = new NavMesh(level.settings, level.level.bounds(new BoundingBox()));
        World other = new World(true);
        NavBuilds own = new NavBuilds(level.settings);
        try {
            MeshObstacleSystem obstacles = new MeshObstacleSystem(other, streamed, level, own);
            other.addSystem(obstacles);
            NavStreamer streamer = new NavStreamer(streamed, level, own);
            streamer.keepRadius = 4f;
            streamer.dropRadius = 8f;
            int crate = other.create();
            other.add(crate, new Transform()).teleport(40f, 0.5f, 8f);
            other.add(crate, new MeshObstacle());
            int asked = level.asked.size;
            for (int i = 0; i < 20; i++) {
                other.runPhase(Phase.UPDATE, TIME);
            }
            assertThat(level.asked.size).as("nothing is there to build anew").isEqualTo(asked);
            assertThat(obstacles.dirtyTiles()).isZero();
            for (float x = 8f; x <= 40f; x += 0.25f) {
                streamer.update(x, 8f);
                other.runPhase(Phase.UPDATE, TIME);
                Thread.sleep(2);
            }
            for (int i = 0; i < 20_000 && !streamer.complete(); i++) {
                streamer.update(40f, 8f);
                Thread.sleep(2);
            }
            assertThat(level.asked.size).as("three tiles, once each").isEqualTo(asked + 3);
            assertThat(TwoGaps.on(streamed, 40f, 0f, 8f)).isFalse();
            assertThat(TwoGaps.on(streamed, 42f, 0f, 8f)).isTrue();
            assertThat(streamed.hasTile(0, 0)).isFalse();
        } finally {
            own.dispose();
        }
    }

    @Test
    void theWorldsEndLetsGo() throws InterruptedException {
        box(8f, 0.5f, 8f, 0.5f, 0.5f, 0.5f);
        frame();
        world.clear();
        assertThat(system.dirtyTiles()).isZero();
        World next = new World(true);
        next.addSystem(new MeshObstacleSystem(next, mesh, level, builds));
        next.runPhase(Phase.UPDATE, TIME);
    }

    @Test
    void misuseIsNamed() {
        NavMesh solo = NavMeshBuilderTest.build(NavMeshBuilderTest.plane(8f), 0f);
        assertThatThrownBy(() -> new MeshObstacleSystem(world, solo, level, builds))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Obstacles need a tiled mesh");
        assertThatThrownBy(() -> new MeshObstacleSystem(world, mesh, level, builds))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("already");
        box(8f, 0f, 8f, 0f, 1f, 1f);
        assertThatThrownBy(this::frame).hasStackTraceContaining("halfSize (0.0,1.0,1.0)");
    }

    @Test
    void prefabsKnowIt() {
        ComponentRegistry registry = new ComponentRegistry();
        NavKit.register(registry);
        assertThat(registry.fields("MeshObstacle")).extracting(FieldInfo::name).contains("shape", "radius", "height",
                "halfSize", "offset", "moveThreshold");
    }

    @Test
    void tilesArePackedIntoNumbers() {
        assertThat(NavTilesChanged.tileX(NavTilesChanged.pack(-3, 5))).isEqualTo(-3);
        assertThat(NavTilesChanged.tileZ(NavTilesChanged.pack(-3, 5))).isEqualTo(5);
        assertThat(NavTilesChanged.tileX(NavTilesChanged.pack(3, -5))).isEqualTo(3);
        assertThat(NavTilesChanged.tileZ(NavTilesChanged.pack(3, -5))).isEqualTo(-5);
    }
}
