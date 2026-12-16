package dev.ember3d.physics;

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
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.scene3d.SpawnPoint;
import java.lang.reflect.Proxy;

/** The test models (written by demo-physics' make_yard.py), loaded without a window. */
final class Models implements AutoCloseable {

    private static final String MANIFEST = """
            { "version": 1, "assets": [
              { "id": "level.bodies", "path": "bodies.gltf", "type": "model", "group": "all" },
              { "id": "level.joints", "path": "joints.gltf", "type": "model", "group": "all" },
              { "id": "model.table", "path": "table.gltf", "type": "model", "group": "all" }
            ] }
            """;

    final GdxAssets assets;
    final ComponentRegistry registry = new ComponentRegistry().register(LevelNode.class, LevelNode::new)
            .register(SpawnPoint.class, SpawnPoint::new);

    Models() {
        GdxNativesLoader.load();
        Gdx.files = new HeadlessFiles();
        Gdx.graphics = new MockGraphics();
        Gdx.gl20 = stub(GL20.class);
        Gdx.gl = Gdx.gl20;
        Gdx.app = stub(Application.class);
        assets = new GdxAssets(AssetManifest.parse(MANIFEST, "test"),
                path -> Gdx.files.internal(path.startsWith("assets-test/") ? path : "assets-test/" + path));
        assets.loadGroup("all").finish();
        new PhysicsComponents().register(registry);
    }

    Scene scene() {
        return new Scene(new PhysicsConfig(), new DefaultEventBus(true), assets);
    }

    LevelLoader loader() {
        return new LevelLoader(assets, new PrefabLibrary(registry, assets, new DefaultEventBus(true)));
    }

    private static <T> T stub(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> r = method.getReturnType();
            return r == boolean.class ? (Object) false : r == int.class ? (Object) 0 : r == float.class ? (Object) 0f
                    : r == long.class ? (Object) 0L : r == String.class ? "" : r == Application.ApplicationType.class
                    ? Application.ApplicationType.HeadlessDesktop : null;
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
