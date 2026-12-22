package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.nav.internal.MeshProbe;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelException;
import dev.ember3d.scene3d.MapFile;
import dev.ember3d.terrain.TerrainData;
import dev.ember3d.terrain.TerrainPlantData;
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

    /** A pond of 0.6 m and a deep one across the way (F3-115, criterion 4). */
    @Test
    void waterIsWadedOrWalkedRoundByTheFiltersCosts() throws Exception {
        TerrainData data = new TerrainData(64, 64, 1f, -5f, 20f);
        for (int z = 0; z <= 64; z++) {
            for (int x = 0; x <= 64; x++) {
                data.setHeight(x, z, Math.abs(x - 32) < 6 && z > 10 && z < 40
                        ? Math.max(0f, (Math.abs(x - 32) - 3) / 3f)
                        : Math.abs(x - 32) < 6 && z >= 48 ? -3f : 1f);
            }
        }
        Files.write(folder.resolve("hills.bin"), data.write());
        game = new TestAssets(folder, TestAssets.tower(), MAP, "terrain.hills", """
                { "version": 1, "data": "heights.hills", "layers": [ { "name": "grass" } ],
                  "waters": [ { "height": 0.6, "from": [0, -10] }, { "height": 0.6, "from": [0, 25] } ] }
                """, "heights.hills", null);
        NavInput input = new NavInput();
        new NavLevelInput(game.assets).add(game.load("map.yard"), input);
        NavMesh mesh = NavMeshBuilderTest.build(input, 0f);
        MeshProbe probe = new MeshProbe(mesh.detour());
        assertThat(probe.areaAt(0f, 0f, -8f)).isEqualTo(NavAreas.WATER);
        assertThat(probe.on(0f, -3f, 25f)).as("too deep to wade").isFalse();

        NavQuery query = new NavQuery(mesh);
        NavMeshPath path = new NavMeshPath();
        Vector3 from = new Vector3(-10f, 1f, -8f);
        Vector3 to = new Vector3(10f, 1f, -8f);
        NavFilter filter = new NavFilter();
        assertThat(query.findPath(from, to, filter, path)).isTrue();
        float straight = path.length();
        filter.setCost(NavAreas.WATER, 20f);
        assertThat(query.findPath(from, to, filter, path)).isTrue();
        assertThat(path.partial()).isFalse();
        assertThat(straight).isLessThan(23f);
        assertThat(path.length()).as("round the pond").isGreaterThan(straight + 5f);
    }

    /** A row of trees with a gap at z = 20 (F3-116, criterion 4). */
    @Test
    void guardsWalkRoundTrunksUntilTheyAreCutDown() throws Exception {
        TerrainData data = new TerrainData(64, 64, 1f, 0f, 20f);
        TerrainPlantData plants = new TerrainPlantData(64, 64);
        for (int i = -32; i <= 32; i++) {
            if (i < 18 || i > 22) {
                plants.addTree("oak", 0f, i, 0f, 1f);
            }
        }
        plants.addTree("bush", 0f, 20f, 0f, 1f);
        Files.write(folder.resolve("hills.bin"), data.write());
        Files.write(folder.resolve("trees.bin"), plants.write());
        game = new TestAssets(folder, TestAssets.tower(), MAP, "terrain.hills", """
                { "version": 1, "data": "heights.hills", "plants": "heights.plants",
                  "layers": [ { "name": "grass" } ],
                  "trees": [ { "name": "oak", "model": "level.tower", "trunk": 0.4 },
                             { "name": "bush", "model": "level.tower", "trunk": 0 } ] }
                """, "heights.hills", null, "heights.plants", "trees.bin");
        Level level = game.load("map.yard");
        NavLevelInput read = new NavLevelInput(game.assets);
        NavInput input = new NavInput();
        read.add(level, input);
        NavMesh mesh = NavMeshBuilderTest.build(input, 0f);
        MeshProbe probe = new MeshProbe(mesh.detour());
        assertThat(probe.on(0f, 0f, 0f)).as("in a trunk").isFalse();
        assertThat(probe.on(0f, 0f, 20f)).as("in a bush").isTrue();
        NavMeshPath path = new NavMeshPath();
        Vector3 from = new Vector3(-5f, 0f, 0f);
        Vector3 to = new Vector3(5f, 0f, 0f);
        assertThat(new NavQuery(mesh).findPath(from, to, new NavFilter(), path)).isTrue();
        assertThat(path.partial()).isFalse();
        assertThat(path.length()).as("through the gap").isGreaterThan(35f);

        int before = level.terrain().version(-3f, -3f, 3f, 3f);
        IntArray near = new IntArray();
        level.terrain().plants().treesNear(0f, 0f, 1.5f, near);
        assertThat(near.size).isEqualTo(3);
        for (int i = 0; i < near.size; i++) {
            level.terrain().plants().removeTree(near.get(i));
        }
        assertThat(level.terrain().version(-3f, -3f, 3f, 3f)).as("the navmesh hears of it").isNotEqualTo(before);
        NavInput after = new NavInput();
        new NavLevelInput(game.assets).add(level, after);
        mesh = NavMeshBuilderTest.build(after, 0f);
        assertThat(new NavQuery(mesh).findPath(from, to, new NavFilter(), path)).isTrue();
        assertThat(path.length()).isLessThan(11f);
    }

    @Test
    void anUnknownNavWordNamesTheLayer() throws Exception {
        start(STYLE.replace("\"water\"", "\"lava\""));
        Level level = game.load("map.yard");
        assertThatThrownBy(() -> new NavLevelInput(game.assets).add(level, new NavInput()))
                .isInstanceOf(LevelException.class).hasMessageContaining("nav of the layer \"swamp\" must be one of");
    }
}
