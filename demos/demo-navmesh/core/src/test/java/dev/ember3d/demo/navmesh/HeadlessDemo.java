package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.utils.GdxNativesLoader;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.core.Phase;
import dev.ember3d.core.Time;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** The demo's assets, prefabs and a world without a window: GL calls do nothing, so nothing is drawn. */
final class HeadlessDemo implements AutoCloseable {

    static final float STEP = 1f / 60f;

    final GdxAssets assets;
    final World world = new World(true);
    final DefaultEventBus events = new DefaultEventBus(true);
    final PrefabLibrary prefabs;
    private final TimeState time = new TimeState(STEP);
    /** A frame as long as a step; {@link TimeState} takes its frames from the engine's loop only. */
    private final Time frame = stub(Time.class, STEP);

    HeadlessDemo() throws IOException {
        GdxNativesLoader.load();
        Gdx.files = new HeadlessFiles();
        Gdx.graphics = new MockGraphics();
        Gdx.gl20 = stub(GL20.class);
        Gdx.gl = Gdx.gl20;
        Gdx.app = stub(Application.class);
        assets = new GdxAssets(AssetManifest.parse(Files.readString(Path.of("assets/manifest.json"),
                StandardCharsets.UTF_8), "demo-navmesh"),
                path -> Gdx.files.local(path.startsWith("assets/") ? path : "assets/" + path));
        assets.loadGroup("global").finish();
        ComponentRegistry registry = new ComponentRegistry();
        new NavMeshDemoComponents().register(registry);
        prefabs = new PrefabLibrary(registry, assets, events);
    }

    /** One fixed step and one frame. */
    void step() {
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
        world.runPhase(Phase.UPDATE, frame);
    }

    private static <T> T stub(Class<T> type) {
        return stub(type, 0f);
    }

    private static <T> T stub(Class<T> type, float number) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> r = method.getReturnType();
            return r == boolean.class ? (Object) false : r == int.class ? (Object) 0 
                    : r == float.class ? (Object) number : r == long.class ? (Object) 0L : r == String.class ? "" : r == Application.ApplicationType.class
                    ? Application.ApplicationType.HeadlessDesktop : null;
        }));
    }

    @Override
    public void close() {
        world.clear();
        assets.dispose();
        Gdx.files = null;
        Gdx.graphics = null;
        Gdx.gl = null;
        Gdx.gl20 = null;
        Gdx.app = null;
    }
}
