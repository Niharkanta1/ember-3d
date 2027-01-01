package dev.ember3d.land;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember3d.terrain.Terrain;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Which pieces are loaded, in what order, and that they go again (F3-183). */
class LandStreamerTest {

    @TempDir
    Path folder;

    private static void run(LandFixture f, LandStreamer streamer, float x, float z) {
        for (int i = 0; i < 5_000; i++) {
            f.assets.update();
            streamer.update(x, z);
            if (streamer.waiting() == 0 && i > 5) {
                return;
            }
        }
        throw new AssertionError("still waiting for " + streamer.waiting());
    }

    @Test
    void primeLoadsWhatIsNearAndTheRestStaysAFarView() throws Exception {
        try (LandFixture f = new LandFixture(folder, 6, 3).write(4, null, true).open()) {
            List<String> loaded = new ArrayList<>();
            f.events.on(PieceLoaded.class, e -> loaded.add(e.name() + " " + e.level().entities().size));
            LandStreamer streamer = f.streamer(30f, 50f, 3f);
            assertThat(streamer.isReady(0f, 0f)).isFalse();
            assertThat(streamer.isReady(900f, 0f)).as("no land there").isTrue();
            streamer.prime(-150f, 0f);
            assertThat(loaded).containsExactlyInAnyOrder("map.0-1 5", "map.1-1 5");
            assertThat(streamer.isReady(-150f, 0f)).isTrue();
            assertThat(f.land.isExact(-160f, 0f)).isTrue();
            assertThat(f.land.isExact(100f, 0f)).isFalse();
            assertThat(Terrain.heightIn(f.world, -160f, 3f)).isEqualTo(f.land.heightAt(-160f, 3f));
            streamer.dispose();
            assertThat(f.world.entityCount()).isZero();
            assertThat(f.assets.isLoaded("map.0-1")).isFalse();
        }
    }

    @Test
    void theOneAheadComesBeforeTheOneBehind() throws Exception {
        try (LandFixture f = new LandFixture(folder, 9, 1).write(0, null, true).open()) {
            List<String> order = new ArrayList<>();
            LandStreamer streamer = f.streamer(5f, 100f, 3f);
            streamer.prime(-20f, 0f);
            for (float x = -20f; x <= 0f; x += 1f) {
                streamer.update(x, 0f);
            }
            f.events.on(PieceLoaded.class, e -> order.add(e.name()));
            f.settings.reach = 40f;   // both beside the middle one are 32 m away
            run(f, streamer, 0f, 0f);
            assertThat(order).containsExactly("map.5-0", "map.3-0");
            streamer.dispose();
        }
    }

    @Test
    void piecesComeAFewMillisecondsAFrameAndGoWhenFar() throws Exception {
        try (LandFixture f = new LandFixture(folder, 8, 1).write(30, null, true).open()) {
            List<String> gone = new ArrayList<>();
            f.events.on(PieceUnloading.class, e -> {
                assertThat(f.world.isAlive(e.level().find("m3"))).as("still whole").isTrue();
                gone.add(e.name());
            });
            LandStreamer streamer = f.streamer(30f, 50f, 0.05f);
            streamer.prime(-220f, 0f);
            int before = f.land.version(0, 0);
            int frames = 0;
            for (float x = -220f; x < 220f; x += 0.5f) {
                f.assets.update();
                streamer.update(x, 0f);
                frames++;
                Thread.sleep(0, 100_000);
            }
            assertThat(frames).isGreaterThan(500);
            run(f, streamer, 220f, 0f);
            for (int i = 0; i < 100; i++) {
                streamer.update(220f, 0f);
            }
            assertThat(gone).startsWith("map.0-0", "map.1-0").hasSizeGreaterThanOrEqualTo(6);
            assertThat(f.land.version(0, 0)).isGreaterThan(before);
            assertThat(f.land.isExact(-220f, 0f)).isFalse();
            assertThat(f.land.heightAt(-220f, 0f)).isNotNaN();
            assertThat(streamer.loaded()).isLessThanOrEqualTo(2);
            assertThat(f.world.entityCount()).as("two pieces and the far view").isLessThan(70);
            streamer.dispose();
            assertThat(f.world.entityCount()).isZero();
        }
    }

    @Test
    void oneThatIsHalfLoadedCanGo() throws Exception {
        try (LandFixture f = new LandFixture(folder, 8, 1).write(60, null, true).open()) {
            LandStreamer streamer = f.streamer(10f, 20f, 0.02f);
            for (int round = 0; round < 40; round++) {
                float x = round % 2 == 0 ? -220f : 220f;
                for (int i = 0; i < round; i++) {   // each time a little further
                    f.assets.update();
                    streamer.update(x, 0f);
                }
            }
            streamer.dispose();
            assertThat(f.world.entityCount()).isZero();
            assertThat(f.assets.isLoaded("map.0-0")).isFalse();
            assertThat(f.assets.isLoaded("map.7-0")).isFalse();
        }
    }

    @Test
    void aBrokenPieceStaysAFarViewAndTheOthersCome() throws Exception {
        try (LandFixture f = new LandFixture(folder, 3, 1).write(0, null, true)) {
            Files.writeString(folder.resolve("1-0.map.json"), "{ \"version\": 5, \"objects\": [ { \"name\": \"a\", "
                    + "\"prefab\": \"prefab.none\", \"position\": [0, 0, 0] } ], \"terrain\": { \"map\": "
                    + "\"terrain.1-0\" } }");
            f.open();
            LandStreamer streamer = f.streamer(60f, 90f, 3f);
            streamer.prime(0f, 0f);
            assertThat(streamer.loaded()).isEqualTo(2);
            assertThat(streamer.waiting()).isZero();
            assertThat(streamer.isReady(0f, 0f)).isFalse();
            assertThat(f.land.heightAt(0f, 0f)).as("from the far view").isNotNaN();
            for (int i = 0; i < 20; i++) {
                streamer.update(i % 2 * 500f, 0f);
            }
            streamer.dispose();
            assertThat(f.world.entityCount()).isZero();
        }
    }

    @Test
    void aTerrainOfAnotherSizeIsRefused() throws Exception {
        try (LandFixture f = new LandFixture(folder, 2, 1).write(0, null, false)) {
            Files.writeString(folder.resolve("0-0.map.json"), "{ \"version\": 5, \"objects\": [], \"terrain\": { "
                    + "\"map\": \"terrain.0-0\", \"position\": [3, 0, 0] } }");
            f.open();
            LandStreamer streamer = f.streamer(60f, 90f, 3f);
            streamer.prime(0f, 0f);
            assertThat(streamer.loaded()).isEqualTo(1);
            assertThat(f.land.heightAt(-10f, 0f)).as("no far view, nothing known").isNaN();
            streamer.dispose();
        }
    }

    @Test
    void wrongUseIsRefused() throws Exception {
        try (LandFixture f = new LandFixture(folder, 2, 1).write(0, null, false).open()) {
            assertThatThrownBy(() -> f.streamer(60f, 50f, 3f)).hasMessageContaining("keep over reach");
            LandStreamer streamer = f.streamer(60f, 90f, 3f);
            assertThatThrownBy(() -> streamer.update(Float.NaN, 0f)).hasMessageContaining("Not a place");
            streamer.dispose();
            streamer.dispose();
            assertThatThrownBy(() -> streamer.update(0f, 0f)).hasMessageContaining("disposed");
        }
    }

    /** Criterion 5: to and fro for as many pieces as an hour's drive has. */
    @Test
    void anHoursDriveDoesNotGrowTheMemory() throws Exception {
        try (LandFixture f = new LandFixture(folder, 8, 1).write(20, null, true).open()) {
            LandStreamer streamer = f.streamer(30f, 50f, 3f);
            long[] used = new long[3];
            for (int part = 0; part < used.length; part++) {
                for (int i = 0; i < 100; i++) {
                    streamer.prime(-220f + i % 8 * 62f, 0f);
                }
                streamer.prime(-220f, 0f);
                used[part] = heap();
            }
            assertThat(f.world.entityCount()).isLessThan(60);
            assertThat(used[2] - used[1]).as(used[0] + ", " + used[1] + ", " + used[2]).isLessThan(300_000L);
            streamer.dispose();
        }
    }

    private static long heap() {
        Runtime r = Runtime.getRuntime();
        long least = Long.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            System.gc();
            least = Math.min(least, r.totalMemory() - r.freeMemory());
        }
        return least;
    }

    @Test
    void theFarPieceIsTakenOutWhileItIsLoaded() throws Exception {
        try (LandFixture f = new LandFixture(folder, 2, 1).write(0, null, true).open()) {
            LandStreamer streamer = f.streamer(10f, 20f, 3f);
            int far = f.world.entityCount();
            assertThat(far).as("one block").isEqualTo(1);
            streamer.prime(-40f, 0f);
            assertThat(f.world.entityCount()).isEqualTo(2);
            streamer.dispose();
            assertThat(f.world.entityCount()).isZero();
        }
    }
}
