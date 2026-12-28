package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.testing.Workers;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Tiles that follow a point (F3-098, criterion 3). */
class NavStreamerTest {

    private static final float TILE = TwoGaps.TILE;
    private static final float LENGTH = 320f;

    private final TwoGaps strip = strip();
    private final NavMesh mesh = new NavMesh(strip.settings, strip.level.bounds(new BoundingBox()));
    private final NavBuilds builds = new NavBuilds(strip.settings);
    private final DefaultEventBus events = new DefaultEventBus(true);

    /** 320 x 64 m with a box every 8 m, in triangles of 8 m, and a hole of 16 m in the ground from x 160. */
    private static TwoGaps strip() {
        NavInput in = new NavInput();
        for (int z = 0; z < 8; z++) {
            for (int x = 0; x < LENGTH / 8; x++) {
                if (x != 20 && x != 21) {
                    TestLevel.floor(in, x * 8f, 0f, z * 8f, x * 8f + 8f, z * 8f + 8f);
                    TestLevel.box(in, x * 8f + 3f, 0f, z * 8f + z % 3, x * 8f + 4f, 1f, z * 8f + z % 3 + 2f);
                }
            }
        }
        return new TwoGaps(in);
    }

    @AfterEach
    void stop() {
        builds.dispose();
    }

    private static float distance(int x, int z, float px, float pz) {
        float dx = Math.max(0f, Math.max(x * TILE - px, px - (x + 1) * TILE));
        float dz = Math.max(0f, Math.max(z * TILE - pz, pz - (z + 1) * TILE));
        return (float) Math.hypot(dx, dz);
    }

    private static boolean readyWithin(NavStreamer streamer, float x, float z) {
        for (int tx = 0; tx < 20; tx++) {
            for (int tz = 0; tz < 4; tz++) {
                if (distance(tx, tz, x, z) <= 32f && !streamer.ready(tx * TILE + 1f, tz * TILE + 1f)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static int fill(NavStreamer streamer, float x, float z) throws InterruptedException {
        for (int frame = 1; frame < 20_000; frame++) {
            streamer.update(x, z);
            if (streamer.complete()) {
                return frame;
            }
            Thread.sleep(1);
        }
        throw new AssertionError("never complete");
    }

    /** As fast as the worker can: other tests may leave it little of the computer. */
    @Test
    void theMeshIsReadyWhereThePointComes() throws InterruptedException {
        ride(20_000_000_000L);
    }

    /** The worker keeps up with the game (F3-175). */
    @Test
    @Tag("timing")
    void theMeshIsReadyInTimeWhereThePointComes() throws InterruptedException {
        ride(0L);
    }

    /** @param late how much later than the game would come to a place its tiles may be there, ns */
    private void ride(long late) throws InterruptedException {
        Workers.first();
        NavStreamer streamer = new NavStreamer(mesh, strip, builds, events);
        streamer.keepRadius = 48f;
        streamer.dropRadius = 64f;
        Set<Integer> told = new HashSet<>();
        events.onGlobal(NavTilesChanged.class, e -> {
            assertThat(e.tiles().size).isPositive();
            for (int i = 0; i < e.tiles().size; i++) {
                int key = e.tiles().get(i);
                boolean there = mesh.hasTile(NavTilesChanged.tileX(key), NavTilesChanged.tileZ(key));
                assertThat(there ? told.add(key) : told.remove(key)).as("told once").isTrue();
            }
        });
        assertThat(streamer.ready(0f, 32f)).isFalse();
        fill(streamer, 0f, 32f);
        assertThat(streamer.ready(0f, 32f)).isTrue();

        // A run of 300 m, twice as fast as the budget's 8 m/s. It hurries, but where a tile is late it waits as long as
        // the game would have taken to come here.
        int frames = 0;
        long start = System.nanoTime();
        for (float x = 0f; x <= 300f; x += 16f / 60f, frames++) {
            streamer.update(x, 32f);
            while (!readyWithin(streamer, x, 32f) && System.nanoTime() - start
                    < late + frames * 1_000_000_000L / 60) {
                Thread.sleep(1);
                streamer.update(x, 32f);
            }
            for (int tx = 0; tx < 20; tx++) {
                for (int tz = 0; tz < 4; tz++) {
                    float away = distance(tx, tz, x, 32f);
                    if (away <= 32f) {
                        assertThat(streamer.ready(tx * TILE + 1f, tz * TILE + 1f)).as("tile %s, %s from %s", tx, tz, x)
                                .isTrue();
                        assertThat(mesh.hasTile(tx, tz)).isEqualTo(tx != 10);
                    }
                    if (away > 64f) {
                        assertThat(mesh.hasTile(tx, tz)).as("tile %s, %s from %s", tx, tz, x).isFalse();
                    }
                }
            }
            Thread.sleep(1);
        }
        fill(streamer, 300f, 32f);
        assertThat(new HashSet<>(Arrays.stream(strip.asked.toArray()).boxed().toList()))
                .as("no tile asked for twice").hasSize(strip.asked.size);
        assertThat(told).hasSize(mesh.tileCount());
        assertThat(frames).isGreaterThan(1000);
    }

    @Test
    void comingBackGivesTheSameMesh() throws InterruptedException {
        NavStreamer streamer = new NavStreamer(mesh, strip, builds);
        streamer.tilesPerFrame = 8;
        streamer.keepRadius = 500f;
        streamer.dropRadius = 500f;
        int frames = fill(streamer, 0f, 32f);
        assertThat(mesh.tileCount()).isEqualTo(76);
        streamer.keepRadius = 20f;
        streamer.dropRadius = 20f;
        streamer.update(300f, 32f);
        assertThat(mesh.tileCount()).isLessThan(20);
        streamer.dropRadius = 500f;
        streamer.keepRadius = 500f;
        fill(streamer, 0f, 32f);
        NavMesh whole = strip.build();
        for (int x = 0; x < 20; x++) {
            for (int z = 0; z < 4; z++) {
                assertThat(mesh.hasTile(x, z)).isEqualTo(whole.hasTile(x, z));
            }
        }
        assertThat(mesh.polygonCount()).isEqualTo(whole.polygonCount());
        assertThat(frames).as("8 a frame at most").isGreaterThanOrEqualTo(10);
        Vector3 from = new Vector3(2f, 0f, 32f);
        assertThat(TwoGaps.way(mesh, from, new Vector3(150f, 0f, 32f)))
                .isEqualTo(TwoGaps.way(whole, from, new Vector3(150f, 0f, 32f)));
    }

    @Test
    void theGamesOwnRequestsAreLeftAlone() throws InterruptedException {
        NavStreamer streamer = new NavStreamer(mesh, strip, builds);
        NavInput own = new NavInput();
        own.set(strip.level);
        builds.request(own, 0, 0, 77);
        assertThat(builds.pending()).isOne();
        fill(streamer, 0f, 32f);
        NavTileData tile = new NavTileData();
        assertThat(builds.poll(tile)).isTrue();
        assertThat(tile.requestId()).isEqualTo(77);
        assertThat(builds.pending()).isZero();
        assertThat(builds.poll(tile)).isFalse();
    }

    @Test
    void aTileThatCannotBeBuiltIsAskedForOnce() throws InterruptedException {
        int[] asked = {0};
        NavTileSource broken = (x, z, out) -> {
            asked[0]++;
            strip.tileInput(x, z, out);
            if (x == 0 && z == 1) {
                out.data.volumes.add(null);   // fails on the worker
            }
            return true;
        };
        NavStreamer streamer = new NavStreamer(mesh, broken, builds);
        streamer.keepRadius = 10f;
        fill(streamer, 8f, 24f);
        int once = asked[0];
        for (int i = 0; i < 20; i++) {
            streamer.update(8f, 24f);
        }
        assertThat(asked[0]).isEqualTo(once).isEqualTo(mesh.tileCount() + 1);
        assertThat(mesh.hasTile(0, 1)).isFalse();
        assertThat(streamer.ready(8f, 24f)).isTrue();
    }

    @Test
    void misuseIsNamed() {
        NavStreamer streamer = new NavStreamer(mesh, strip, builds);
        streamer.dropRadius = streamer.keepRadius - 1f;
        assertThatThrownBy(() -> streamer.update(0f, 0f)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("dropRadius");
        assertThatThrownBy(() -> new NavStreamer(mesh, strip, builds)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already");
        assertThatThrownBy(() -> builds.keeper(mesh, new TwoGaps())).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("same");
        NavMesh solo = NavMeshBuilderTest.build(NavMeshBuilderTest.plane(8f), 0f);
        assertThatThrownBy(() -> new NavStreamer(solo, strip, builds)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("tiled");
    }
}
