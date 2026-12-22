package dev.ember3d.demo.tiles;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;

/** The demo's assets and a world, without a window. */
abstract class HeadlessTiles {

    final GdxAssets assets;
    final PrefabLibrary prefabs;
    final World world = new World(true);
    final DefaultEventBus events = new DefaultEventBus(true);
    final TimeState time = new TimeState(1f / 60f);

    HeadlessTiles() throws Exception {
        GdxNativesLoader.load();
        Gdx.files = new HeadlessFiles();
        Gdx.graphics = new MockGraphics();
        Gdx.gl20 = stub(GL20.class);
        Gdx.gl = Gdx.gl20;
        Gdx.app = stub(Application.class);
        assets = new GdxAssets(AssetManifest.parse(Files.readString(Path.of("assets/manifest.json"),
                StandardCharsets.UTF_8), "demo"),
                path -> Gdx.files.local(path.startsWith("assets/") ? path : "assets/" + path));
        assets.loadGroup("global").finish();
        ComponentRegistry registry = new ComponentRegistry();
        new TilesComponents().register(registry);
        prefabs = new PrefabLibrary(registry, assets, events);
    }

    @AfterEach
    void unload() {
        assets.dispose();
        Gdx.files = null;
        Gdx.graphics = null;
        Gdx.gl = null;
        Gdx.gl20 = null;
        Gdx.app = null;
    }

    private static <T> T stub(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> r = method.getReturnType();
            return r == boolean.class ? (Object) false : r == int.class ? (Object) 0 : r == float.class ? (Object) 0f
                    : r == long.class ? (Object) 0L : r == String.class ? "" : r == Application.ApplicationType.class
                    ? Application.ApplicationType.HeadlessDesktop : null;
        }));
    }

    Vector3 at(int entity) {
        return world.get(entity, Transform.class).position;
    }
}
