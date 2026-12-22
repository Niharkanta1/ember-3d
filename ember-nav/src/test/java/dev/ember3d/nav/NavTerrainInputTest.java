package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.nav.internal.MeshProbe;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelException;
import dev.ember3d.scene3d.MapFile;
import dev.ember3d.terrain.TerrainData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A terrain as ground of a navmesh: what is steep, a hole or a layer of its own (F3-113). */
class NavTerrainInputTest {

    private static final String STYLE = """
            { "version": 1, "data": "heights.hills", "layers": [ { "name": "grass" },
              { "name": "swamp", "nav": "water" } ] }
            """;
    private static final String MAP = """
            { "version": 5, "objects": [], "terrain": { "map": "terrain.hills", "position": [0, 0, 0] } }
            """;

    @TempDir
    Path folder;
    private TestAssets game;

    /** 64 x 64 m: a ridge of 12 m along x = 0 with a gap at z above 20, a swamp in the west, a hole in the east. */
    private void start(String style) throws Exception {
        TerrainData data = new TerrainData(64, 64, 1f, 0f, 20f);
        for (int z = 0; z <= 64; z++) {
            for (int x = 0; x <= 64; x++) {
                int worldX = x - 32;
                int worldZ = z - 32;
                data.setHeight(x, z, Math.abs(worldX) <= 2 && worldZ < 20 ? 12f : 1f);
                boolean swamp = worldX < -15 && worldX > -25;
                data.setWeights(x, z, swamp ? 0f : 1f, swamp ? 1f : 0f, 0f, 0f);
                data.setHole(x, z, worldX > 10 && worldX < 20 && worldZ > -5 && worldZ < 5);
            }
        }
        Files.write(folder.resolve("hills.bin"), data.write());
        game = new TestAssets(folder, TestAssets.tower(), MAP, "terrain.hills", style, "heights.hills", null);
    }

    @AfterEach
    void close() {
        NavAreas.reset();
        game.world.clear();
        game.close();
    }

    @Test
    void whatIsSteepOrAHoleIsLeftOutAndLayersAreAreas() throws Exception {
        start(STYLE);
        Level level = game.load("map.yard");
        NavInput loaded = new NavInput();
        assertThat(new NavLevelInput(game.assets).add(level, loaded)).isPositive();
        check(loaded);

        NavInput unloaded = new NavInput();
        MapFile map = MapFile.read("map.yard", new JsonReader().parse(MAP), new ArrayList<>());
        new NavLevelInput(game.assets).add(map, null, unloaded);
        assertThat(unloaded.triangleCount()).isEqualTo(loaded.triangleCount());
        check(unloaded);
    }

    private static void check(NavInput input) {
        MeshProbe probe = new MeshProbe(NavMeshBuilderTest.build(input, 0f).detour());
        assertThat(probe.areaAt(-8f, 1f, 0f)).as("grass").isEqualTo(NavAreas.GROUND);
        assertThat(probe.areaAt(-20f, 1f, 0f)).as("swamp").isEqualTo(NavAreas.WATER);
        assertThat(probe.on(15f, 1f, 0f)).as("over the hole").isFalse();
        assertThat(probe.on(2.5f, 6.5f, 0f)).as("on the ridge's side").isFalse();
        assertThat(probe.reaches(-8f, 1f, 0f, 8f, 1f, 0f)).as("round the ridge").isTrue();
    }

    @Test
    void anUnknownNavWordNamesTheLayer() throws Exception {
        start(STYLE.replace("\"water\"", "\"lava\""));
        Level level = game.load("map.yard");
        assertThatThrownBy(() -> new NavLevelInput(game.assets).add(level, new NavInput()))
                .isInstanceOf(LevelException.class).hasMessageContaining("nav of the layer \"swamp\" must be one of");
    }
}
