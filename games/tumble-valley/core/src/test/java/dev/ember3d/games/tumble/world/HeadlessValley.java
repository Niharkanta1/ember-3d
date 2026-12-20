package dev.ember3d.games.tumble.world;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.utils.GdxNativesLoader;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.games.tumble.TumbleComponents;
import dev.ember3d.kit.procgen.LootRoller;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.save.WorldFlags;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The game's assets, prefabs, physics and a world without a window, for the tests: GL calls do nothing, so ground
 * meshes are made but never drawn. Close it after each test.
 */
public final class HeadlessValley implements AutoCloseable {

    public final GdxAssets assets;
    public final World world = new World(true);
    public final DefaultEventBus events = new DefaultEventBus(true);
    public final TimeState time = new TimeState(1f / 60f);
    public final PrefabLibrary prefabs;
    public final Physics physics;
    public final ValleyData data;

    public HeadlessValley() throws IOException {
        GdxNativesLoader.load();
        Gdx.files = new HeadlessFiles();
        Gdx.graphics = new MockGraphics();
        Gdx.gl20 = stub(GL20.class);
        Gdx.gl = Gdx.gl20;
        Gdx.app = stub(Application.class);
        assets = new GdxAssets(AssetManifest.parse(withoutSounds(Files.readString(Path.of("assets/manifest.json"),
                StandardCharsets.UTF_8)), "tumble-valley"),
                path -> Gdx.files.local(path.startsWith("assets/") ? path : "assets/" + path));
        assets.loadGroup("global").finish();
        ComponentRegistry registry = new ComponentRegistry();
        new TumbleComponents().register(registry);
        prefabs = new PrefabLibrary(registry, assets, events);
        physics = new Physics(world, assets, events);
        data = ValleyData.read(assets);
    }

    /** The manifest without its sounds, which need an audio backend; one asset a line, as the game's is written. */
    private static String withoutSounds(String manifest) {
        StringBuilder out = new StringBuilder();
        for (String line : manifest.split("\n")) {
            if (!line.contains("\"type\": \"sound\"")) {
                out.append(line).append('\n');
            }
        }
        return out.toString().replace("},\n  ]", "}\n  ]");
    }

    /** The valley of {@code seed} with the phone's medium detail; physics steps come after its systems. */
    public ValleyWorld valley(long seed) {
        return new ValleyWorld(world, events, assets, prefabs, physics, data, new WorldFlags(events), seed,
                new ValleyWorld.Detail(5, 0.5f, 2));
    }

    /** As {@link #valley(long)}, with the game's flags (a loaded save) and the items of its detours. */
    public ValleyWorld valley(long seed, WorldFlags flags, LootRoller loot) {
        return new ValleyWorld(world, events, assets, prefabs, physics, data, flags, seed,
                new ValleyWorld.Detail(5, 0.5f, 2), loot);
    }

    /** Adds the physics step; call after adding the systems that act before it. */
    public void addPhysics() {
        world.addSystem(new PhysicsSystem(world, physics));
    }

    /** One fixed step and one frame. */
    public void step() {
        world.runPhase(Phase.INPUT, time);
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
        world.runPhase(Phase.UPDATE, time);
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
        world.clear();
        assets.dispose();
        Gdx.files = null;
        Gdx.graphics = null;
        Gdx.gl = null;
        Gdx.gl20 = null;
        Gdx.app = null;
    }
}
