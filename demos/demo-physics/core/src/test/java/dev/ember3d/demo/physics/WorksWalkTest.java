package dev.ember3d.demo.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
import com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.animation.AnimationStateChanged;
import dev.ember3d.animation.AnimationStates;
import dev.ember3d.animation.AnimationStatesSystem;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.character.CharacterAnimationSystem;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.character.Crushed;
import dev.ember3d.kit.character.Landed;
import dev.ember3d.kit.character.LedgeGrab;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.common.TriggerZoneSystem;
import dev.ember3d.kit.common.ZoneEntered;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.kit.travel.MapExit;
import dev.ember3d.physics.PathMover;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The character walks through the real map of "Works" (F3-064, criterion 11), without a window. */
class WorksWalkTest {

    private final GdxAssets assets;
    private final World world = new World(true);
    private final DefaultEventBus events = new DefaultEventBus(true);
    private final TimeState time = new TimeState(1f / 60f);
    private final List<Object> sent = new ArrayList<>();
    private final List<String> states = new ArrayList<>();
    private final Level level;
    private Physics physics;
    private final int hero;
    private final CharacterController walker;

    WorksWalkTest() throws Exception {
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
        new PhysicsDemoComponents().register(registry);
        physics = new Physics(world, assets, events);
        world.addSystem(new CharacterControllerSystem(world, events, new PhysicsCharacters(physics)));
        world.addSystem(new PhysicsSystem(world, physics));
        world.addSystem(new CharacterAnimationSystem(world, events));
        world.addSystem(new AnimationStatesSystem(world, assets, events));
        events.onGlobal(AnimationStateChanged.class, c -> states.add(c.to()));
        events.onGlobal(Landed.class, sent::add);
        events.onGlobal(Crushed.class, sent::add);
        level = new LevelLoader(assets, new PrefabLibrary(registry, assets, events)).load(world, "map.works");
        hero = level.find("walker");
        walker = world.get(hero, CharacterController.class);
    }

    private static <T> T stub(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            Class<?> r = method.getReturnType();
            return r == boolean.class ? (Object) false : r == int.class ? (Object) 0 : r == float.class ? (Object) 0f
                    : r == long.class ? (Object) 0L : r == String.class ? "" : r == Application.ApplicationType.class
                    ? Application.ApplicationType.HeadlessDesktop : null;
        }));
    }

    @AfterEach
    void close() {
        world.clear();
        assets.dispose();
        Gdx.files = null;
        Gdx.graphics = null;
        Gdx.gl = null;
        Gdx.gl20 = null;
        Gdx.app = null;
    }

    private Vector3 at(int entity) {
        return world.get(entity, Transform.class).position;
    }

    private void step() {
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
        world.runPhase(Phase.UPDATE, time);
    }

    private void rest(float seconds) {
        walker.moveX = 0f;
        walker.moveZ = 0f;
        for (int i = 0; i < seconds * 60f; i++) {
            step();
        }
    }

    /** Walks straight to a place on the plane, and says where it got stuck. */
    private void walk(float x, float z) {
        for (int i = 0; i < 600; i++) {
            float dx = x - at(hero).x;
            float dz = z - at(hero).z;
            float away = (float) Math.sqrt(dx * dx + dz * dz);
            if (away < 0.1f) {
                return;
            }
            float part = Math.min(1f, away * 3f) / away;
            walker.moveX = dx * part;
            walker.moveZ = dz * part;
            step();
        }
        throw new AssertionError("on the way to " + x + ", " + z + " it is stuck at " + at(hero) + ", wall "
                + (walker.wall == World.NONE ? "none" : world.name(walker.wall)));
    }

    /** The way out to the yard (F3-126); from its arrival it is a few steps. */
    @Test
    void throughTheGateIsAnExit() {
        List<String> zones = new ArrayList<>();
        world.addSystem(new TriggerZoneSystem(world, events));
        events.onGlobal(ZoneEntered.class, z -> zones.add(z.name()));
        world.tag(hero, "player");
        IntArray arrival = level.spawnPoints("gate", new IntArray());
        assertThat(arrival.size).isEqualTo(1);
        world.get(hero, Transform.class).teleport(at(arrival.first()));
        rest(0.5f);
        assertThat(zones).as("the arrival is beside the exit").isEmpty();
        int barrel = level.find("barrel-lift");
        world.get(barrel, Transform.class).teleport(-4.9f, 1f, 1.2f);
        step();
        physics.setVelocity(barrel, -3f, 0f, 0f);
        rest(1f);
        assertThat(at(barrel).x).as("the barrel went through the gate").isLessThan(-5.5f);
        assertThat(zones).as("only the player sets it off").isEmpty();
        walk(-5.2f, 1.2f);
        assertThat(zones).containsExactly("exit-yard");
        MapExit exit = world.get(level.find("exit-yard"), MapExit.class);
        assertThat(exit.map + " " + exit.arrival).isEqualTo("map.yard gate");
    }

    @Test
    void overTheStairsTheBridgeAndTheRamp() {
        walk(-3.4f, 0.9f);
        walk(-4.6f, 2.6f);
        walk(-2.6f, 2.6f);
        assertThat(at(hero).y).as("on the bank").isBetween(1.48f, 1.52f);
        walk(0f, 2.6f);
        assertThat(at(hero).y).as("on the hanging bridge").isBetween(0.9f, 1.4f);
        assertThat(world.name(walker.ground)).startsWith("plank");
        walk(2.6f, 2.6f);
        assertThat(at(hero).y).isBetween(1.48f, 1.52f);
        walk(6.5f, 2.6f);
        assertThat(at(hero).y).isLessThan(0.6f);
        assertThat(sent).as("without a fall").isEmpty();
        assertThat(states).as("nor the look of one").containsExactly("move");
    }

    @Test
    void upTheShaftOrTheBoardsOntoTheTower() {
        Intent intent = world.add(hero, new Intent());
        world.get(hero, Transform.class).teleport(-7.5f, 1f, -7f);
        intent.moveX = 1f;
        for (int i = 0; i < 900 && !(walker.grounded && at(hero).y > 4.9f); i++) {
            LedgeGrab ledge = world.get(hero, LedgeGrab.class);
            boolean wall = !walker.grounded && walker.wall != World.NONE && walker.velocity.y < 1f;
            if (wall && at(hero).y < 3f) {
                intent.moveX = walker.wallNormal.x;
            }
            if (walker.grounded || wall || ledge.hanging) {
                intent.jump = true;
                intent.jumpHeld = true;
            }
            step();
        }
        assertThat(world.name(walker.ground)).as("at " + at(hero)).isEqualTo("shaft-tower");
        assertThat(states).contains("rise", "fall").containsAnyOf("hang", "climb");
        assertThat(world.get(hero, AnimationStates.class).state()).isIn("move", "land", "climb");
        assertThat(at(hero).y).isCloseTo(5f, within(0.03f));

        world.get(hero, Transform.class).teleport(-4.1f, 1f, -7f);
        intent.moveX = 0f;
        for (int i = 0; i < 60; i++) {
            step();
        }
        for (int board = 1; board <= 2; board++) {
            intent.jump = true;
            for (int i = 0; i < 90; i++) {
                step();
            }
            if (board == 1) {
                assertThat(world.name(walker.ground)).isEqualTo("board-1");
            }
        }
        assertThat(world.name(walker.ground)).isEqualTo("board-2");
        intent.drop = true;
        for (int i = 0; i < 60; i++) {
            step();
        }
        assertThat(world.name(walker.ground)).isEqualTo("board-1");
    }

    @Test
    void downAWallItSlidesUntilItStands() {
        Intent intent = world.add(hero, new Intent());
        world.get(hero, Transform.class).teleport(-7.5f, 1f, -7f);
        intent.moveX = 1f;
        intent.jumpHeld = true;
        for (int i = 0; i < 240; i++) {
            intent.jump = i == 60;
            step();
        }
        assertThat(states).containsSubsequence("rise", "slide", "move");
        assertThat(states).last().isEqualTo("move");
    }

    @Test
    void throughTheDoors() {
        walk(0f, -0.6f);
        walk(0f, -2.4f);
        assertThat(at(hero).z).isLessThan(-2.2f);
        assertThat(sent).isEmpty();
    }

    @Test
    void upTheLiftOverTheTowerAndAwayOnTheFerry() {
        walk(-3.4f, 0.9f);
        walk(-4.7f, 1.6f);
        walk(-4.7f, 3.9f);
        walk(-6.2f, 4.3f);
        rest(0.5f);
        int lift = level.find("lift");
        assertThat(walker.ground).isEqualTo(lift);
        world.get(lift, PathMover.class).running = true;
        rest(3f);
        assertThat(at(hero).y).isGreaterThan(2.9f);
        walk(-8f, 5.4f);
        int ferry = level.find("ferry");
        for (int i = 0; i < 3600 && !(at(ferry).x < -8.55f && at(ferry).z < 7.05f); i++) {
            rest(0.02f);
        }
        walk(-8f, 6.4f);   // beside the crates
        rest(0.1f);
        assertThat(walker.ground).isEqualTo(ferry);
        Vector3 place = new Vector3(at(hero)).sub(at(ferry));
        rest(4f);
        assertThat(at(ferry).x).as("under way").isGreaterThan(-5f);
        assertThat(new Vector3(at(hero)).sub(at(ferry)).dst(place)).isLessThan(0.02f);
        assertThat(sent).isEmpty();
    }
}
