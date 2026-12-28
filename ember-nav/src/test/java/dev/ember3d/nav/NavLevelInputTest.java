package dev.ember3d.nav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.LogConfig;
import dev.ember3d.nav.internal.MeshProbe;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelException;
import dev.ember3d.scene3d.MapFile;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Navmesh input from levels and maps (F3-099, criterion 1 and errors), with {@code tower.gltf} of make_tower.py. */
class NavLevelInputTest {

    private static final String YARD = """
            { "version": 3, "base": "level.tower", "objects": [
              { "name": "wall", "model": "level.tower", "position": [0, 50, 0], "nav": "ignore" },
              { "name": "marsh", "position": [-15, 0, 0], "scale": [4, 2, 4], "nav": "water" },
              { "name": "corner", "position": [17, 0, 14], "rotation": [90, 0, 0] },
              { "name": "pillar", "parent": "corner", "position": [-3, 1.5, 0], "scale": [2, 3, 2],
                "collider": "box", "nav": "block" },
              { "name": "leap", "position": [16, 0, 0], "rotation": [90, 0, 0],
                "properties": { "navLink": true, "start": [0, 0, 2], "end": [0, 0, -2], "kind": "custom", "id": 9 } }
            ] }
            """;

    @TempDir
    Path folder;
    private TestAssets game;

    private Level tower(String... changes) throws IOException {
        String text = TestAssets.tower();
        for (int i = 0; i < changes.length; i += 2) {
            assertThat(text).contains(changes[i]);
            text = text.replace(changes[i], changes[i + 1]);
        }
        game = new TestAssets(folder, text, YARD);
        return game.load("level.tower");
    }

    @AfterEach
    void close() {
        NavAreas.reset();
        if (game != null) {
            game.close();
        }
    }

    private static NavMesh build(NavInput input, float tileSize) {
        NavMeshSettings settings = NavMeshBuilderTest.settings(tileSize);
        return new NavMeshBuilder(settings).build(input);
    }

    private void checkTower(NavMesh mesh) {
        MeshProbe probe = new MeshProbe(mesh.detour());
        assertThat(probe.areaAt(5f, 0f, 5f)).as("the ground").isEqualTo(NavAreas.GROUND);
        assertThat(probe.areaAt(-12f, 3f, -12f)).as("the tower's top").isEqualTo(NavAreas.GROUND);
        assertThat(probe.on(12f, 3f, -12f)).as("the ledge").isTrue();
        assertThat(probe.on(12f, 0f, -12f)).as("under the ledge").isTrue();
        assertThat(probe.reaches(5f, 0f, 5f, 12f, 3f, -12f)).as("up the ramp").isTrue();
        assertThat(probe.on(-12f, 0f, -12f)).as("inside the tower").isFalse();
        for (float y : new float[] {0f, 1.5f, 3f}) {
            assertThat(probe.on(-10f, y, 10f)).as("in or on the block at %s", y).isFalse();
            assertThat(probe.on(-8f, y, 12f)).as("in or on the block at %s", y).isFalse();
        }
        assertThat(probe.on(0f, 0f, 10f)).as("in the turned block").isFalse();
        assertThat(probe.on(0f, 4f, 10f)).as("on the turned block").isFalse();
        assertThat(probe.on(1.5f, 0f, 8.5f)).as("too near the turned block's side").isFalse();
        assertThat(probe.on(2.3f, 0f, 7.7f)).as("off its side, inside its box").isTrue();
        assertThat(probe.areaAt(10f, 0f, 12f)).as("the pool").isEqualTo(NavAreas.WATER);
        assertThat(probe.areaAt(5f, 0f, 12f)).as("beside the pool").isEqualTo(NavAreas.GROUND);
        assertThat(probe.areaAt(2f, 0f, 0f)).as("the lawn").isEqualTo(NavAreas.GRASS);
        assertThat(probe.on(-4f, 0f, 0f)).as("in the bush, which is ignored").isTrue();
        assertThat(probe.on(-8f, 0f, 0f)).as("at the statue, which says nothing").isTrue();
        assertThat(probe.on(14f, 0f, 2f)).as("at the prefab").isTrue();
        // Blender's true is 1 as well; a drop one way, a jump and a ladder both ways.
        assertThat(probe.links().split(" ")).containsExactlyInAnyOrder("1>1", "0=2", "2=3");
        assertThat(probe.reaches(5f, 0f, 5f, -12f, 3f, -12f)).as("up the ladder").isTrue();
    }

    @Test
    void theWordsMakeAMeshWithEveryFloorTheWaterAndTheLinks() throws IOException {
        Level level = tower();
        NavInput input = new NavInput();
        assertThat(new NavLevelInput(game.assets).add(level, input)).isEqualTo(input.triangleCount()).isEqualTo(74);
        checkTower(build(input, 0f));
        checkTower(build(input, 16f));
    }

    @Test
    void itsTilesAreThoseOfTheWholeLevel() throws IOException {
        Level level = tower();
        NavLevelInput source = new NavLevelInput(game.assets);
        source.add(level, new NavInput());
        NavMeshSettings settings = NavMeshBuilderTest.settings(16f);
        assertThatThrownBy(() -> source.tileInput(0, 0, new NavInput())).hasMessageContaining("setTiling");
        source.setTiling(settings, null);
        BoundingBox bounds = new BoundingBox(new Vector3(-20f, -1f, -20f), new Vector3(20f, 5f, 20f));
        NavMesh mesh = new NavMesh(settings, bounds);
        NavMeshBuilder builder = new NavMeshBuilder(settings);
        NavTileData tile = new NavTileData();
        for (int z = -2; z < 2; z++) {
            for (int x = -2; x < 2; x++) {
                NavInput in = new NavInput();
                assertThat(source.tileInput(x, z, in)).isTrue();
                if (builder.buildTile(in, x, z, tile)) {
                    mesh.addTile(tile);
                }
            }
        }
        checkTower(mesh);
        assertThat(source.tileInput(5, 5, new NavInput())).as("far off").isFalse();
        source.setTiling(settings, new BoundingBox(new Vector3(0f, 0f, 0f), new Vector3(10f, 1f, 10f)));
        assertThat(source.tileInput(-2, 0, new NavInput())).as("out of the bounds given").isFalse();
        assertThat(source.version(0, 0)).isZero();
        source.clear();
        assertThat(source.tileInput(0, 0, new NavInput())).as("cleared").isFalse();
        assertThatThrownBy(() -> source.setTiling(NavMeshBuilderTest.settings(0f), null))
                .hasMessageContaining("tileSize");
    }

    @Test
    void mapsAreReadLoadedOrNot() throws IOException {
        tower();
        Level yard = game.loader.load(game.world, "map.yard", new Matrix4());
        NavInput loaded = new NavInput();
        new NavLevelInput(game.assets).add(yard, loaded);
        Level base = game.load("level.tower");
        List<String> problems = new ArrayList<>();
        MapFile map = MapFile.read("map.yard", game.assets.get("map.yard", JsonValue.class), problems);
        assertThat(problems).isEmpty();
        NavInput placed = new NavInput();
        new NavLevelInput(game.assets).add(map, base, placed);

        for (NavInput input : List.of(loaded, placed)) {
            MeshProbe probe = new MeshProbe(build(input, 0f).detour());
            assertThat(probe.areaAt(-15f, 0f, 0f)).as("an object without a model marks its cube")
                    .isEqualTo(NavAreas.WATER);
            assertThat(probe.on(17f, 0f, 17f)).isFalse();
            assertThat(probe.on(17f, 3f, 17f)).isFalse();
            assertThat(probe.links()).contains("4>9");
            assertThat(probe.on(12f, 3f, -12f)).as("the base").isTrue();
            // Turned by 90 degrees, its Z is the world's X.
            assertThat(input.data.linkEnds.get(input.data.linkEnds.size - 6)).isEqualTo(18f,
                    org.assertj.core.api.Assertions.within(1e-4f));
        }
    }

    @Test
    void aMovedOrDestroyedThingIsReadAsItIsNow() throws IOException {
        Level level = tower();
        level.world().destroy(level.find("Block"));
        level.world().transforms().setWorldPosition(level.find("Pool"), -10f, 0f, 10f);
        NavInput input = new NavInput();
        new NavLevelInput(game.assets).add(level, input);
        MeshProbe probe = new MeshProbe(build(input, 0f).detour());
        assertThat(probe.areaAt(-10f, 0f, 10f)).isEqualTo(NavAreas.WATER);
        assertThat(probe.areaAt(10f, 0f, 12f)).isEqualTo(NavAreas.GROUND);
    }

    @Test
    void aGamesOwnAreaIsAWordOnceItIsDefined() throws IOException {
        NavAreas.define("mud");
        Level level = tower("\"nav\": \"water\"", "\"nav\": \"mud\"");
        NavInput input = new NavInput();
        new NavLevelInput(game.assets).add(level, input);
        assertThat(new MeshProbe(build(input, 0f).detour()).areaAt(10f, 0f, 12f)).isEqualTo(NavAreas.find("mud"));
    }

    @Test
    void whatCannotBeIsNamedAndNothingIsAdded() throws IOException {
        assertThatThrownBy(() -> tower("\"nav\": \"water\"", "\"nav\": \"wter\"")).as("the loader knows the word")
                .isInstanceOf(LevelException.class).hasMessageContaining("Pool").hasMessageContaining("wter");
        game.close();
        String broken = TestAssets.tower().replace("\"nav\": \"water\"", "\"nav\": \"wter\"")
                .replace("\"Jump.end\"", "\"Jump.stop\"").replace("\"kind\": \"ladder\"", "\"kind\": \"stairs\"")
                .replace("\"radius\": 1.0", "\"radius\": 0");
        game = new TestAssets(folder, broken, YARD);
        Level level = game.loader.setStrict(false).load(game.world, "level.tower");
        NavInput input = new NavInput();
        assertThatThrownBy(() -> new NavLevelInput(game.assets).add(level, input)).isInstanceOf(LevelException.class)
                .hasMessageContaining("\"Pool\": nav must be one of walk, block, ignore, ground, water, door, grass")
                .hasMessageContaining("\"Jump\"").hasMessageContaining("ends with \"end\"")
                .hasMessageContaining("\"Climb\"").hasMessageContaining("jump, drop, ladder, door, custom")
                .hasMessageContaining("\"Hop\"").hasMessageContaining("radius");
        assertThat(input.triangleCount()).isZero();
    }

    @Test
    void theHashIsTheLevels() throws IOException {
        Level level = tower();
        NavInput input = new NavInput();
        new NavLevelInput(game.assets).add(level, input);
        NavInput again = new NavInput();
        new NavLevelInput(game.assets).add(game.load("level.tower"), again);
        assertThat(again.hash()).isEqualTo(input.hash());
        again.addLink(new Vector3(), new Vector3(1f, 0f, 0f), 1f, true, NavLinkKind.JUMP, 0);
        assertThat(again.hash()).isNotEqualTo(input.hash());
        level.world().transforms().setWorldPosition(level.find("Block"), -10f, 1.5f, 10.01f);
        NavInput moved = new NavInput();
        new NavLevelInput(game.assets).add(level, moved);
        assertThat(moved.hash()).isNotEqualTo(input.hash());

        NavMeshSettings settings = NavMeshBuilderTest.settings(0f);
        byte[] bytes = NavMeshBytes.write(new NavMeshBuilder(settings).build(input), input);
        assertThat(NavMeshBytes.readBaked(bytes, settings, input).polygonCount()).isPositive();
        List<String> warnings = new ArrayList<>();
        LogConfig.removeSink(LogConfig.consoleSink());
        LogConfig.addSink((log, category, message, error) -> warnings.add(category + " " + log + " " + message));
        try {
            assertThat(NavMeshBytes.readBaked(bytes, settings, moved)).isNull();
        } finally {
            LogConfig.resetToDefaults();
        }
        assertThat(warnings).singleElement().asString().startsWith("nav WARN").contains("the level has changed")
                .contains("bakeNavMeshes");
        assertThat(NavMeshBytes.readBaked(new byte[3], settings, input)).isNull();
        settings.agentRadius = 0.7f;
        assertThat(NavMeshBytes.readBaked(bytes, settings, input)).isNull();
        assertThat(NavMeshBytes.read(bytes, NavMeshBuilderTest.settings(0f)).polygonCount()).isPositive();
    }

    /** Measures reading a level of the size of the budget (100 x 100 m, 50 ms on the phone). */
    @Test
    @Tag("timing")
    void readingALevelIsQuick() throws IOException {
        Level level = tower();
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 40; i++) {
            long start = System.nanoTime();
            new NavLevelInput(game.assets).add(level, new NavInput());
            best = Math.min(best, System.nanoTime() - start);
        }
        float[] grid = new float[3 * 101 * 101];
        int[] sides = new int[6 * 100 * 100];
        for (int i = 0, t = 0; i < 101 * 101; i++) {
            grid[i * 3] = i % 101;
            grid[i * 3 + 2] = i / 101;
            if (i % 101 < 100 && i / 101 < 100) {
                for (int k : new int[] {i, i + 101, i + 102, i, i + 102, i + 1}) {
                    sides[t++] = k;
                }
            }
        }
        long fine = Long.MAX_VALUE;
        for (int i = 0; i < 20; i++) {
            long start = System.nanoTime();
            new NavInput().addSolid(grid, 101 * 101, sides, sides.length, new Matrix4(), NavAreas.GROUND);
            fine = Math.min(fine, System.nanoTime() - start);
        }
        System.out.printf("reading the tower: %.2f ms; a sheet of 20000 triangles as a solid: %.2f ms%n", best / 1e6,
                fine / 1e6);
        assertThat(best + fine).isLessThan(50_000_000L);
    }

    /** A doorway or floor that lies exactly on the top of a wall below stays a way (F3-117). */
    @Test
    void aFloorOnABlockedWallIsAWay() {
        for (float high : new float[] {3f, 0.4f}) {
            NavInput input = new NavInput();
            wall(input, 4f, 6f, high);
            TestLevel.floor(input, 0f, 0f, 0f, 10f, 10f);
            if (high == 3f) {
                TestLevel.floor(input, 0f, high, 0f, 4f, 10f);
                TestLevel.floor(input, 4f, high, 3f, 6f, 7f);
                TestLevel.floor(input, 6f, high, 0f, 10f, 10f);
            }
            MeshProbe probe = new MeshProbe(build(input, 0f).detour());
            assertThat(probe.on(5f, 0f, 5f)).as("in the wall of %s m", high).isFalse();
            assertThat(probe.reaches(2f, 0f, 5f, 8f, 0f, 5f)).as("through the wall of %s m", high).isFalse();
            if (high == 3f) {
                assertThat(probe.reaches(2f, high, 5f, 8f, high, 5f)).as("over the wall").isTrue();
                assertThat(probe.on(5f, high, 1f)).as("on its bare top").isFalse();
            } else {
                assertThat(probe.on(5f, high, 5f)).as("on the low block").isFalse();
            }
        }
    }

    private static void wall(NavInput input, float x0, float x1, float high) {
        float[] corners = {x0, 0f, 0f, x1, 0f, 0f, x1, 0f, 10f, x0, 0f, 10f,
                x0, high, 0f, x1, high, 0f, x1, high, 10f, x0, high, 10f};
        int[] sides = {0, 1, 2, 0, 2, 3, 4, 6, 5, 4, 7, 6, 0, 5, 1, 0, 4, 5, 1, 6, 2, 1, 5, 6, 2, 7, 3, 2, 6, 7,
                3, 4, 0, 3, 7, 4};
        input.addSolid(corners, 8, sides, sides.length, new Matrix4(), NavAreas.NONE);
    }
}
