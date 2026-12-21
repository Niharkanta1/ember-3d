package dev.ember3d.tools.assets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.nav.NavInput;
import dev.ember3d.nav.NavKit;
import dev.ember3d.nav.NavLevelInput;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshBuilder;
import dev.ember3d.nav.NavMeshBytes;
import dev.ember3d.nav.NavMeshSettings;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Baked navmeshes (F3-099, criterion 2), read as a game does: through its manifest, with its own registry. */
class NavBakeTest {

    private static final Path TOWER = Path.of("../../ember-nav/src/test/resources/assets-test/levels/tower.gltf");
    private static final String SETTINGS = "{ \"cellSize\": 0.25, \"tileSize\": 0 }";
    private static final String BAKE = "{ \"meshes\": [ { \"level\": \"levels/tower.gltf\", \"settings\": " + SETTINGS
            + " }, { \"level\": \"map.yard\" } ] }";
    private static final String YARD = """
            { "version": 2, "base": "model.tower", "objects": [
              { "name": "pillar", "model": "model.tower", "position": [60, 0, 0], "nav": "block" },
              { "name": "barrel", "prefab": "prefab.barrel", "position": [3, 0, 3], "set": { "Loot.table": "x" } }
            ] }
            """;

    @TempDir
    Path dir;

    @BeforeEach
    void files() throws IOException {
        write("levels/tower.gltf", Files.readString(TOWER, StandardCharsets.UTF_8));
        write("maps/yard.map.json", YARD);
        write("prefabs/prefab.barrel.json", "{ \"version\": 1, \"components\": { \"Transform\": {} } }");
        write("manifest.json", "{ \"version\": 1, \"assets\": [] }");
        ManifestTool.update(dir, false);
    }

    @AfterEach
    void clear() {
        Gdx.files = null;
        Gdx.graphics = null;
        Gdx.gl = null;
        Gdx.gl20 = null;
        Gdx.app = null;
    }

    private void write(String path, String text) throws IOException {
        Path file = dir.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    /** The baked mesh of a level as a game gets it, or null when it no longer fits; checked against a built one. */
    private NavMesh play(String level, String baked, NavMeshSettings settings) throws IOException {
        Gdx.files = new HeadlessFiles();
        Gdx.graphics = new MockGraphics();
        Gdx.gl20 = nothing(GL20.class);
        Gdx.gl = Gdx.gl20;
        Gdx.app = nothing(Application.class);
        GdxAssets assets = new GdxAssets(AssetManifest.parse(Files.readString(dir.resolve("manifest.json")), "game"),
                path -> Gdx.files.absolute(Path.of(path).isAbsolute() ? path : dir.resolve(path).toString()));
        try {
            assets.loadGroup("global").finish();
            ComponentRegistry registry = new ComponentRegistry();
            NavKit.register(registry);
            Level loaded = new LevelLoader(assets, new PrefabLibrary(registry, assets, new DefaultEventBus(false)))
                    .setStrict(false).load(new World(false), level);
            NavInput input = new NavInput();
            new NavLevelInput(assets).add(loaded, input);
            NavMesh mesh = NavMeshBytes.readBaked(assets.get(baked, byte[].class), settings, input);
            if (mesh != null) {
                assertThat(NavMeshBytes.write(mesh)).as("the same as built at loading")
                        .isEqualTo(NavMeshBytes.write(new NavMeshBuilder(settings).build(input)));
            }
            return mesh;
        } finally {
            assets.dispose();
        }
    }

    private static <T> T nothing(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> r = method.getReturnType();
            return r == boolean.class ? (Object) false : r == int.class ? (Object) 0 : r == float.class ? (Object) 0f
                    : r == long.class ? (Object) 0L : r == String.class ? ""
                    : r == Application.ApplicationType.class ? Application.ApplicationType.HeadlessDesktop : null;
        }));
    }

    @Test
    void theBakedMeshIsTheBuiltOneUntilTheLevelChanges() throws IOException {
        write("nav/bake.json", BAKE);
        List<String> done = NavBake.bake(dir);
        assertThat(done).hasSize(2);
        assertThat(done.get(0)).startsWith("levels/tower.navmesh: 74 triangles").contains("run assetManifest");
        assertThat(done.get(1)).startsWith("maps/yard.navmesh: ");
        ManifestTool.update(dir, false);
        assertThat(Files.readString(dir.resolve("manifest.json"))).contains("\"nav.tower\"").contains("\"binary\"");
        assertThat(NavBake.bake(dir).get(0)).as("listed now").doesNotContain("assetManifest");

        NavMeshSettings settings = NavMeshSettings.read(new JsonReader().parse(SETTINGS));
        assertThat(settings.cellSize).isEqualTo(0.25f);
        NavMesh mesh = play("model.tower", "nav.tower", settings);
        assertThat(mesh).isNotNull();
        assertThat(mesh.polygonCount()).isPositive();
        assertThat(play("map.yard", "nav.yard", new NavMeshSettings())).isNotNull();
        assertThat(play("model.tower", "nav.tower", new NavMeshSettings())).as("other settings").isNull();

        moveBlock();
        assertThat(play("model.tower", "nav.tower", settings)).as("a node has moved").isNull();
        assertThat(play("map.yard", "nav.yard", new NavMeshSettings())).as("the map's base has changed").isNull();
        NavBake.bake(dir);
        assertThat(play("model.tower", "nav.tower", settings)).isNotNull();
    }

    private void moveBlock() throws IOException {
        JsonValue root = new JsonReader().parse(Files.readString(dir.resolve("levels/tower.gltf")));
        for (JsonValue node = root.get("nodes").child; node != null; node = node.next) {
            if (node.getString("name").equals("Block")) {
                node.get("translation").get(0).set(-9.9, null);
            }
        }
        write("levels/tower.gltf", root.toJson(com.badlogic.gdx.utils.JsonWriter.OutputType.json));
    }

    @Test
    void mistakesAreNamed() throws IOException {
        refused("nav/bake.json");
        write("nav/bake.json", "{ \"mesh\": [] }");
        refused("unknown key \"mesh\"");
        write("nav/bake.json", "{ \"meshes\": [ { \"level\": \"levels/castle.gltf\" } ] }");
        refused("levels/castle.gltf");
        write("nav/bake.json", "{ \"meshes\": [ { \"settings\": {} } ] }");
        refused("needs a \"level\"");
        write("nav/bake.json", BAKE.replace("cellSize", "cellsize"));
        refused("cellsize");
        write("nav/bake.json", BAKE.replace("0.25", "\"fine\""));
        refused("must be a number");
        write("nav/bake.json", BAKE);
        write("levels/tower.gltf", Files.readString(TOWER).replace("\"nav\": \"water\"", "\"nav\": \"mud\""));
        refused("Pool");
        write("nav/bake.json", BAKE.replace("{ \"meshes\"", "{ \"areas\": [\"mud\"], \"meshes\""));
        assertThat(NavBake.bake(dir)).hasSize(2);
    }

    private void refused(String why) {
        assertThatThrownBy(() -> NavBake.bake(dir)).isInstanceOf(IOException.class).hasMessageContaining(why);
    }
}
