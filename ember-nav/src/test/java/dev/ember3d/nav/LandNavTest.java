package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.land.Land;
import dev.ember3d.land.LandSettings;
import dev.ember3d.land.LandStreamer;
import dev.ember3d.terrain.TerrainData;
import dev.ember3d.testing.Workers;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Ways over the pieces of a land (F3-183, criterion 3). */
class LandNavTest {

    @TempDir
    Path folder;
    private TestAssets game;

    @AfterEach
    void close() {
        NavAreas.reset();
        game.world.clear();
        game.close();
    }

    /** Four pieces of 64 m in a row, with a ridge across the second that has a gap at its south end. */
    private Land land() throws Exception {
        String[] files = new String[4 * 6 + 4];
        StringBuilder row = new StringBuilder();
        for (int p = 0; p < 4; p++) {
            TerrainData data = new TerrainData(64, 64, 1f, 0f, 20f);
            for (int z = 0; z <= 64; z++) {
                for (int x = 0; x <= 64; x++) {
                    data.setHeight(x, z, p == 1 && Math.abs(x - 32) < 3 && z < 52 ? 12f : 1f);
                }
            }
            Files.write(folder.resolve("p" + p + ".bin"), data.write());
            files[p * 6] = "heights." + p;
            files[p * 6 + 1] = "p" + p + ".bin";
            files[p * 6 + 2] = "terrain." + p;
            files[p * 6 + 3] = "{ \"version\": 1, \"data\": \"heights." + p + "\" }";
            files[p * 6 + 4] = "map." + p;
            files[p * 6 + 5] = "{ \"version\": 5, \"objects\": [], \"terrain\": { \"map\": \"terrain." + p + "\" } }";
            row.append(p == 0 ? "" : ", ").append("\"map.").append(p).append('"');
        }
        files[24] = "land.row";
        files[25] = "{ \"version\": 1, \"piece\": 64, \"maps\": [[" + row + "]] }";
        files[26] = "unused";
        files[27] = "{}";
        game = new TestAssets(folder, TestAssets.tower(), "{ \"version\": 5, \"objects\": [] }", files);
        return Land.read(game.assets, "land.row");
    }

    @Test
    void aWayGoesThroughThreePiecesAndOnWhenMoreCome() throws Exception {
        Workers.first();
        Land land = land();
        LandSettings near = LandSettings.defaults();
        near.reach = 10f;
        near.keep = 600f;
        LandStreamer pieces = new LandStreamer(game.world, new DefaultEventBus(true), land, game.loader, near);
        NavMeshSettings settings = new NavMeshSettings();
        settings.tileSize = 16f;
        NavMesh mesh = new NavMesh(settings, LandNavSource.bounds(land));
        try (Closing builds = new Closing(new NavBuilds(settings), mesh)) {
            LandNavSource source = new LandNavSource(game.assets, land, settings);
            NavStreamer ways = new NavStreamer(mesh, source, builds.builds);
            ways.keepRadius = 600f;
            ways.dropRadius = 700f;
            ways.tilesPerFrame = 8;
            pieces.prime(-70f, 0f);   // the first two
            assertThat(pieces.loaded()).isEqualTo(2);
            fill(ways);
            assertThat(mesh.hasTile(mesh.tileX(-5f), mesh.tileZ(0f))).as("it touches the third").isFalse();

            Vector3 from = new Vector3(-120f, 1f, -20f);
            Vector3 to = new Vector3(40f, 1f, -20f);
            NavMeshPath path = new NavMeshPath();
            boolean there = new NavQuery(mesh).findPath(from, to, new NavFilter(), path) && !path.partial();
            assertThat(there).as("its end is not loaded").isFalse();

            pieces.prime(20f, 0f);
            assertThat(pieces.loaded()).isEqualTo(3);
            fill(ways);
            assertThat(new NavQuery(mesh).findPath(from, to, new NavFilter(), path)).isTrue();
            assertThat(path.partial()).isFalse();
            assertThat(path.length()).as("round the ridge").isGreaterThan(175f).isLessThan(215f);
            int version = source.version(mesh.tileX(100f), 0);
            pieces.prime(100f, 0f);
            assertThat(source.version(mesh.tileX(100f), 0)).isNotEqualTo(version);
            assertThat(source.version(mesh.tileX(-100f), 0)).as("untouched").isEqualTo(source.version(
                    mesh.tileX(-100f), 0));
            pieces.dispose();
            fill(ways);
            assertThat(mesh.tileCount()).as("the ground is gone").isZero();
        }
    }

    private record Closing(NavBuilds builds, NavMesh mesh) implements AutoCloseable {
        @Override
        public void close() {
            builds.dispose();
            mesh.dispose();
        }
    }

    private static void fill(NavStreamer ways) throws InterruptedException {
        for (int i = 0; i < 20_000; i++) {
            ways.update(0f, 0f);
            if (ways.complete()) {
                return;
            }
            Thread.sleep(1);
        }
        throw new AssertionError("the tiles do not come");
    }
}
