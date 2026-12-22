package dev.ember3d.nav;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.utils.GdxNativesLoader;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Levels loaded from a folder as a game does, without a window. */
final class TestAssets implements AutoCloseable {

    static final Path TOWER = Path.of("src/test/resources/assets-test/levels/tower.gltf");
    private static final String MANIFEST = """
            { "version": 1, "assets": [
              { "id": "level.tower", "path": "tower.gltf", "type": "model", "group": "all" },
              { "id": "map.yard", "path": "yard.map.json", "type": "json", "group": "all" },
              { "id": "prefab.crate", "path": "crate.json", "type": "prefab", "group": "all" }
            ] }
            """;

    final GdxAssets assets;
    final World world = new World(true);
    final LevelLoader loader;

    /**
     * The tower as it is, or with some of its text changed, and a map over it.
     *
     * @param jsons more files: the id and the text of each; without a text it is the binary file {@code hills.bin}
     *     that is in the folder already, and a text such as {@code trees.bin} is the name of another
     */
    TestAssets(Path folder, String tower, String map, String... jsons) throws IOException {
        StringBuilder more = new StringBuilder();
        for (int i = 0; i < jsons.length; i += 2) {
            if (jsons[i + 1] == null || jsons[i + 1].endsWith(".bin")) {
                more.append(", { \"id\": \"").append(jsons[i]).append("\", \"path\": \"")
                        .append(jsons[i + 1] == null ? "hills.bin" : jsons[i + 1])
                        .append("\", \"type\": \"binary\", \"group\": \"all\" }\n");
                continue;
            }
            Files.writeString(folder.resolve(jsons[i] + ".json"), jsons[i + 1]);
            more.append(", { \"id\": \"").append(jsons[i]).append("\", \"path\": \"").append(jsons[i])
                    .append(".json\", \"type\": \"json\", \"group\": \"all\" }\n");
        }
        Files.writeString(folder.resolve("tower.gltf"), tower);
        Files.writeString(folder.resolve("yard.map.json"), map);
        Files.writeString(folder.resolve("crate.json"), "{ \"version\": 1, \"components\": { \"Transform\": {} } }");
        GdxNativesLoader.load();
        Gdx.files = new HeadlessFiles();
        Gdx.graphics = new MockGraphics();
        Gdx.gl20 = nothing(GL20.class);
        Gdx.gl = Gdx.gl20;
        Gdx.app = nothing(Application.class);
        assets = new GdxAssets(AssetManifest.parse(MANIFEST.replace("] }", more.append("] }")), "test"),
                path -> Gdx.files.absolute(Path.of(path).isAbsolute() ? path : folder.resolve(path).toString()));
        assets.loadGroup("all").finish();
        ComponentRegistry registry = new ComponentRegistry();
        NavKit.register(registry);
        loader = new LevelLoader(assets, new PrefabLibrary(registry, assets, new DefaultEventBus(true)));
    }

    static String tower() throws IOException {
        return Files.readString(TOWER, StandardCharsets.UTF_8);
    }

    Level load(String id) {
        return loader.load(world, id);
    }

    private static <T> T nothing(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> r = method.getReturnType();
            return r == boolean.class ? (Object) false : r == int.class ? (Object) 0 : r == float.class ? (Object) 0f
                    : r == long.class ? (Object) 0L : r == String.class ? ""
                    : r == Application.ApplicationType.class ? Application.ApplicationType.HeadlessDesktop : null;
        }));
    }

    @Override
    public void close() {
        assets.dispose();
        Gdx.files = null;
        Gdx.graphics = null;
        Gdx.gl = null;
        Gdx.gl20 = null;
        Gdx.app = null;
    }
}
