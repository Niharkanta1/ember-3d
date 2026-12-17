package dev.ember3d.demo.platformer25d;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.audio.MockAudio;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.demo.platformer.component.Checkpoint;
import dev.ember3d.demo.platformer.component.PlatformerComponents;
import dev.ember3d.demo.platformer.rules.LevelRun;
import dev.ember3d.demo.platformer.rules.LevelRunListener;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** The real level with its physics and rules, without a window, and a hero steered by the test. */
final class HeadlessLevel implements AutoCloseable, LevelRunListener {

    private static final float STEP = 1f / 60f;
    private static final Path ASSETS = Path.of("../../platformer-common/core/assets");

    final World world = new World(true);
    final Level level;
    final Physics physics;
    final LevelRun run;
    final List<String> environments = new ArrayList<>();
    final List<Integer> checkpoints = new ArrayList<>();

    private final GdxAssets assets;
    private final DefaultEventBus events = new DefaultEventBus(true);
    private final TimeState time = new TimeState(STEP);
    private Intent intent;

    HeadlessLevel(String map) throws Exception {
        GdxNativesLoader.load();
        Gdx.files = new HeadlessFiles();
        Gdx.graphics = new MockGraphics();
        Gdx.audio = new MockAudio();
        Gdx.gl20 = stub(GL20.class);
        Gdx.gl = Gdx.gl20;
        Gdx.app = stub(Application.class);
        String manifest = Files.readString(ASSETS.resolve("manifest.json"), StandardCharsets.UTF_8);
        assets = new GdxAssets(AssetManifest.parse(manifest, "platformer"), path -> Gdx.files.local(
                Path.of(path).startsWith(ASSETS) ? path : ASSETS.resolve(path).toString()));
        assets.loadGroup("global").finish();
        ComponentRegistry registry = new ComponentRegistry();
        new PlatformerComponents().register(registry);
        PrefabLibrary prefabs = new PrefabLibrary(registry, assets, events);
        physics = new Physics(world, assets, events);
        world.addSystem(new CharacterControllerSystem(world, events, new PhysicsCharacters(physics)));
        world.addSystem(new PhysicsSystem(world, physics));
        level = new LevelLoader(assets, prefabs).load(world, map);
        physics.makeBodies();
        run = new LevelRun(world, physics, events, prefabs, level, this);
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
        events.beginFrame();
        events.flush();
        run.update(STEP);
    }

    Intent intent() {
        return intent;
    }

    Vector3 feet() {
        return place(run.hero());
    }

    Vector3 place(String name) {
        return place(level.find(name));
    }

    private Vector3 place(int entity) {
        return world.get(entity, Transform.class).position;
    }

    CharacterController controller() {
        return world.get(run.hero(), CharacterController.class);
    }

    String ground() {
        int ground = controller().ground;
        return ground == World.NONE ? "nothing" : world.name(ground);
    }

    /** Steps until something is so, or fails with what was waited for and where the hero was. */
    void until(String what, float seconds, BooleanSupplier reached) {
        int falls = run.falls();
        for (int i = 0; i < seconds * 60f; i++) {
            if (reached.getAsBoolean()) {
                return;
            }
            step();
            if (run.falls() > falls) {
                throw new AssertionError("hurt while waiting for: " + what);
            }
        }
        throw new AssertionError("not in " + seconds + " s: " + what + "; the hero is at " + feet() + " on " + ground());
    }

    /** Runs along the ground to {@code x}, over steps and through doors. */
    void runTo(float x) {
        float way = Math.signum(x - feet().x);
        intent.moveX = way;
        until("running to " + x, 20f, () -> (x - feet().x) * way <= 0f);
        intent.moveX = 0f;
    }

    void rest(float seconds) {
        intent.moveX = 0f;
        for (int i = 0; i < seconds * 60f; i++) {
            step();
        }
    }

    /** Jumps in direction {@code way} (-1, 0 or 1), a second time at the top if asked, until it stands or hangs. */
    void jump(float way, boolean twice) {
        intent.moveX = way;
        intent.jump = true;
        intent.jumpHeld = true;
        step();
        step();
        if (twice) {
            until("the top of the jump", 2f, () -> controller().velocity.y < 1f);
            intent.jump = true;
            step();
        }
    }

    void jumpOnto(String ground, float way, boolean twice) {
        jump(way, twice);
        until("standing on " + ground, 5f, () -> controller().grounded && ground().equals(ground));
        intent.moveX = 0f;
        intent.jumpHeld = false;
    }

    @Override
    public void close() {
        world.clear();
        assets.dispose();
        Gdx.files = null;
        Gdx.graphics = null;
        Gdx.audio = null;
        Gdx.gl = null;
        Gdx.gl20 = null;
        Gdx.app = null;
    }

    // ---- what the rules tell ----

    @Override
    public void heroSpawned(int hero) {
        intent = world.add(hero, new Intent());
    }

    @Override
    public void checkpointReached(int checkpoint) {
        checkpoints.add(world.get(checkpoint, Checkpoint.class).order);
    }

    @Override
    public void environmentEntered(String environment, float blendSeconds) {
        environments.add(environment);
    }

    @Override
    public void coinTaken(Vector3 place) {
        // Counted by the run.
    }

    @Override
    public void heroHurt(Vector3 place) {
        // Counted by the run.
    }

    @Override
    public void springUsed(Vector3 place) {
        // Seen by where the hero goes.
    }

    @Override
    public void finished() {
        // Asked from the run.
    }
}
