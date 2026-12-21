package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.collision.BoundingBox;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The nav worker (F3-095, criterion 4). */
class NavBuildsTest {

    private static final float TILE = 16f;
    private static final long TIMEOUT = 20_000_000_000L;

    private final NavMeshSettings settings = NavMeshBuilderTest.settings(TILE);
    private final NavBuilds builds = new NavBuilds(settings);

    @AfterEach
    void stop() {
        builds.dispose();
    }

    private NavTileData next() throws InterruptedException {
        NavTileData out = new NavTileData();
        long start = System.nanoTime();
        while (!builds.poll(out)) {
            assertThat(System.nanoTime() - start).as("a tile in time").isLessThan(TIMEOUT);
            Thread.sleep(1);
        }
        return out;
    }

    @Test
    void tilesOfTheWorkerAreThoseOfTheMainThread() throws InterruptedException {
        NavInput level = TestLevel.build();
        byte[] expected = NavMeshBytes.write(new NavMeshBuilder(settings).build(level));
        NavMesh mesh = new NavMesh(settings, level.bounds(new BoundingBox()));
        NavInput copy = new NavInput();
        copy.set(level);
        level.clear();   // the copy does not hang on it
        int id = 0;
        for (int z = -1; z <= 2; z++) {
            for (int x = -1; x <= 2; x++) {
                builds.request(copy, x, z, id++);
            }
        }
        for (int i = 0; i < id; i++) {
            assertThat(builds.pending()).isEqualTo(id - i);
            NavTileData tile = next();
            assertThat(tile.requestId()).as("in their order").isEqualTo(i);
            assertThat(tile.failed()).isFalse();
            mesh.addTile(tile);
        }
        assertThat(builds.pending()).isZero();
        assertThat(NavMeshBytes.write(mesh)).isEqualTo(expected);
    }

    @Test
    void aFailedBuildComesBackAndTheWorkerGoesOn() throws InterruptedException {
        NavInput broken = NavMeshBuilderTest.plane(TILE);
        broken.data.triangles.set(0, 1_000_000);   // a vertex that is not there
        builds.request(broken, 0, 0, 5);
        builds.request(NavMeshBuilderTest.plane(TILE), 0, 0, 6);
        NavTileData failed = next();
        assertThat(failed.failed()).isTrue();
        assertThat(failed.requestId()).isEqualTo(5);
        NavMesh mesh = new NavMesh(settings, NavMeshBuilderTest.plane(TILE).bounds(new BoundingBox()));
        assertThatThrownBy(() -> mesh.addTile(failed)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("failed");
        NavTileData good = next();
        assertThat(good.failed()).isFalse();
        assertThat(good.isEmpty()).isFalse();
    }

    @Test
    void disposeStopsTheThread() throws InterruptedException {
        for (int i = 0; i < 20; i++) {
            builds.request(TestLevel.build(), 0, 0, i);
        }
        assertThat(workers()).isPositive();
        builds.dispose();
        builds.dispose();
        assertThatThrownBy(builds::pending).isInstanceOf(IllegalStateException.class);
        long start = System.nanoTime();
        while (workers() > 0) {
            assertThat(System.nanoTime() - start).as("the thread ends in time").isLessThan(TIMEOUT);
            Thread.sleep(5);
        }
    }

    private static long workers() {
        return Thread.getAllStackTraces().keySet().stream().filter(t -> t.getName().equals("ember-nav")).count();
    }

    @Test
    void aSoloMeshHasNoWorker() {
        assertThatThrownBy(() -> new NavBuilds(NavMeshBuilderTest.settings(0f)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
