package dev.ember3d.demo.platformer.fixture;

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
public final class HeadlessLevel implements AutoCloseable, LevelRunListener {

    private static final float STEP = 1f / 60f;
    private static final Path ASSETS = Path.of("../../platformer-common/core/assets");

    public final World world = new World(true);
    public final Level level;
    public final Physics physics;
    public final LevelRun run;
    public final List<String> environments = new ArrayList<>();
    public final List<Integer> checkpoints = new ArrayList<>();

    private final GdxAssets assets;
    private final DefaultEventBus events = new DefaultEventBus(true);
    private final TimeState time = new TimeState(STEP);
    private Runnable afterStep = () -> { };
    private Intent intent;

    public HeadlessLevel(String map) throws Exception {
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

    public void step() {
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
        run.update(STEP);
        afterStep.run();
    }

    /** Runs after every step, also after those of the helpers below. */
    public void afterEachStep(Runnable check) {
        afterStep = check;
    }

    public TimeState time() {
        return time;
    }

    public Intent intent() {
        return intent;
    }

    public Vector3 feet() {
        return place(run.hero());
    }

    public Vector3 place(String name) {
        return place(level.find(name));
    }

    private Vector3 place(int entity) {
        return world.get(entity, Transform.class).position;
    }

    public CharacterController controller() {
        return world.get(run.hero(), CharacterController.class);
    }

    public String ground() {
        int ground = controller().ground;
        return ground == World.NONE ? "nothing" : world.name(ground);
    }

    /** Steps until something is so, or fails with what was waited for and where the hero was. */
    public void until(String what, float seconds, BooleanSupplier reached) {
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

    /** Runs along the ground to a place, over steps and through doors; straight, in any direction. */
    public void runTo(float x, float z) {
        until("running to " + x + ", " + z, 30f, () -> {
            float wayX = x - feet().x;
            float wayZ = z - feet().z;
            float distance = (float) Math.hypot(wayX, wayZ);
            float speed = Math.min(1f, distance * 2f);
            intent.moveX = wayX / Math.max(distance, 0.001f) * speed;
            intent.moveZ = wayZ / Math.max(distance, 0.001f) * speed;
            return distance < 0.25f;
        });
        intent.moveX = 0f;
        intent.moveZ = 0f;
    }

    /** Runs along the ground to {@code x}, over steps and through doors. */
    public void runTo(float x) {
        float way = Math.signum(x - feet().x);
        intent.moveX = way;
        until("running to " + x, 20f, () -> (x - feet().x) * way <= 0f);
        intent.moveX = 0f;
    }

    public void rest(float seconds) {
        intent.moveX = 0f;
        intent.moveZ = 0f;
        for (int i = 0; i < seconds * 60f; i++) {
            step();
        }
    }

    /** Jumps in direction {@code way} (-1, 0 or 1), a second time at the top if asked, until it stands or hangs. */
    public void jump(float way, boolean twice) {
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

    public void jumpOnto(String ground, float way, boolean twice) {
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
    public void crystalTaken(Vector3 place, int left) {
        // Counted by the run.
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
