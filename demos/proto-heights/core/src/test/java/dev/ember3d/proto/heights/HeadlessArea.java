package dev.ember3d.proto.heights;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.audio.MockAudio;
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
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.proto.heights.scene.HeightsScene;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** The prototype's area with its physics, without a window, loaded strictly as a dev build does. */
final class HeadlessArea implements AutoCloseable {

    static final float STEP = 1f / 60f;
    private static final Path ASSETS = Path.of("assets");

    final World world = new World(true);
    final DefaultEventBus events = new DefaultEventBus(true);
    final Physics physics;
    final PrefabLibrary prefabs;
    final Level level;
    private final GdxAssets assets;
    private final TimeState time = new TimeState(STEP);
    /** A frame as long as a step, for the systems of {@code UPDATE}. */
    private final Time frame = (Time) Proxy.newProxyInstance(Time.class.getClassLoader(), new Class<?>[] {Time.class},
            (proxy, method, args) -> method.getName().equals("delta") || method.getName().equals("unscaledDelta")
                    ? (Object) STEP : method.invoke(time, args));

    HeadlessArea() throws Exception {
        GdxNativesLoader.load();
        Gdx.files = new HeadlessFiles();
        Gdx.graphics = new MockGraphics();
        Gdx.audio = new MockAudio();
        Gdx.gl20 = stub(GL20.class);
        Gdx.gl = Gdx.gl20;
        Gdx.app = stub(Application.class);
        String manifest = Files.readString(ASSETS.resolve("manifest.json"), StandardCharsets.UTF_8);
        assets = new GdxAssets(AssetManifest.parse(manifest, "proto-heights"), path -> Gdx.files.local(
                Path.of(path).startsWith(ASSETS) ? path : ASSETS.resolve(path).toString()));
        assets.loadGroup("global").finish();
        ComponentRegistry registry = new ComponentRegistry();
        new HeightsComponents().register(registry);
        prefabs = new PrefabLibrary(registry, assets, events);
        physics = new Physics(world, assets, events);
        level = new LevelLoader(assets, prefabs).setStrict(true).load(world, HeightsScene.MAP);
        physics.makeBodies();
    }

    /** Adds the physics system last, after the systems a test adds. */
    void addPhysicsSystem() {
        world.addSystem(new PhysicsSystem(world, physics));
    }

    private static <T> T stub(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> result = method.getReturnType();
            return result == boolean.class ? (Object) false : result == int.class ? (Object) 0
                    : result == float.class ? (Object) 0f : result == long.class ? (Object) 0L
                    : result == String.class ? "" : result == Application.ApplicationType.class
                    ? Application.ApplicationType.HeadlessDesktop : null;
        }));
    }

    void step() {
        world.runPhase(Phase.FIXED, time);
        world.runPhase(Phase.UPDATE, frame);
        events.beginFrame();
        events.flush();
    }

    void steps(int count) {
        for (int i = 0; i < count; i++) {
            step();
        }
    }

    int find(String name) {
        return level.find(name);
    }

    @Override
    public void close() {
        physics.dispose();
        assets.dispose();
    }
}
