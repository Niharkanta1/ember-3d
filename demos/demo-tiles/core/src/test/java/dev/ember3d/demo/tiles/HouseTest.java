package dev.ember3d.demo.tiles;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessFiles;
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
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.tiles.TileSide;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The house of tiles without a window (F3-109, criteria 2 and 3). */
class HouseTest {

    private final GdxAssets assets;
    private final World world = new World(true);
    private final DefaultEventBus events = new DefaultEventBus(true);
    private final TimeState time = new TimeState(1f / 60f);
    private final HousePlay play;
    private final LevelLoader loader;
    private final CharacterController walker;

    HouseTest() throws Exception {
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
        PrefabLibrary prefabs = new PrefabLibrary(registry, assets, events);
        loader = new LevelLoader(assets, prefabs);
        play = new HousePlay(world, assets, prefabs, events, TilesDemo.HOUSE);
        walker = world.get(play.player, CharacterController.class);
        settle();
    }

    @AfterEach
    void close() {
        world.clear();
        play.dispose();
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

    private Vector3 at(int entity) {
        return world.get(entity, Transform.class).position;
    }

    /** Waits for the navmesh's worker. */
    private int settle() throws InterruptedException {
        int frames = 0;
        do {
            play.update(0L);
            Thread.sleep(5);
            frames++;
        } while (!play.settled() && frames < 4000);
        assertThat(play.settled()).isTrue();
        return frames;
    }

    private void step() {
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
        world.runPhase(Phase.UPDATE, time);
        play.update(0L);
    }

    /** Walks straight; false when it does not get there. */
    private boolean walk(float x, float z) {
        for (int i = 0; i < 400; i++) {
            float dx = x - at(play.player).x;
            float dz = z - at(play.player).z;
            float away = (float) Math.sqrt(dx * dx + dz * dz);
            if (away < 0.1f) {
                walker.moveX = 0f;
                walker.moveZ = 0f;
                return true;
            }
            float part = Math.min(1f, away * 3f) / away;
            walker.moveX = dx * part;
            walker.moveZ = dz * part;
            step();
        }
        return false;
    }

    @Test
    void thePlayerWalksInAndUpTheStairsAndWallsStopIt() {
        assertThat(walk(17f, 28f)).isTrue();
        assertThat(walk(17f, 24f)).as("through the door, at " + at(play.player)).isTrue();
        assertThat(walk(17f, 17f)).isTrue();
        assertThat(walk(23f, 17f)).as("through the inner door").isTrue();
        assertThat(walk(23f, 25f)).isTrue();
        assertThat(walk(25f, 25f)).isTrue();
        assertThat(walk(25f, 19f)).as("up the stairs, at " + at(play.player)).isTrue();
        assertThat(at(play.player).y).isBetween(2.95f, 3.1f);
        assertThat(play.tiles.storey(at(play.player).y + 0.1f)).isEqualTo(1);
        assertThat(walk(25f, 10f)).as("the outer wall holds").isFalse();
        assertThat(at(play.player).z).isBetween(14.3f, 14.7f);
    }

    /** The phone writes the same number (criterion 1); it changes when the pieces or the city do. */
    @Test
    void theCityHasThePiecesItHasOnThePhone() {
        World city = new World(true);
        Level level = CityScene.load(loader, city);
        assertThat(String.format("%08x", CityScene.fingerprint(city, level, assets))).isEqualTo("2b2c3568");
        city.clear();
    }

    @Test
    void theGuardFindsTheWayUp() {
        world.get(play.player, Transform.class).teleport(3f, 0.05f, 37f);   // out of its sight
        float highest = 0f;
        boolean downAgain = false;
        for (int i = 0; i < 60 * 40; i++) {
            step();
            highest = Math.max(highest, at(play.guard).y);
            downAgain |= highest > 2.9f && at(play.guard).y < 0.2f;
        }
        assertThat(highest).as("upstairs").isBetween(2.9f, 3.2f);
        assertThat(downAgain).isTrue();
    }

    /** Keeps the guard before the wall, with its eyes on it. */
    private void post() {
        world.get(play.guard, Transform.class).teleport(19f, 0.05f, 19f);
        world.get(play.guard, Transform.class).setRotation(90f, 0f, 0f);
    }

    @Test
    void aWallThatIsTakenAwayOpensViewWayAndShot() throws InterruptedException {
        world.get(play.player, Transform.class).teleport(23f, 0.05f, 19f);
        for (int i = 0; i < 30; i++) {
            step();
            post();
        }
        assertThat(world.get(play.guard, Brain.class).state).as("it sees nothing").isEqualTo("patrol");
        assertThat(play.shoot(-1f, 0f)).isTrue();
        assertThat(play.hit.point.x).as("the wall stops the shot").isBetween(20.05f, 20.15f);
        String mesh = "" + play.mesh.version();
        assertThat(play.tiles.wall(10, 9, TileSide.MINUS_X, 0)).isNotZero();

        assertThat(play.breakHit()).isTrue();
        assertThat(play.tiles.wall(10, 9, TileSide.MINUS_X, 0)).isZero();
        long start = System.nanoTime();
        play.update(0L);
        step();
        assertThat(play.shoot(-1f, 0f)).isTrue();
        assertThat(play.hit.entity).as("the shot meets the guard").isEqualTo(play.guard);
        settle();
        assertThat((System.nanoTime() - start) / 1e6).as("milliseconds until the navmesh follows").isLessThan(500.0);
        assertThat("" + play.mesh.version()).isNotEqualTo(mesh);
        int steps = 0;
        while (!world.get(play.guard, Brain.class).state.equals("hunt") && steps++ < 30) {
            post();
            step();
        }
        assertThat(steps).as("steps until the guard sees the player").isLessThan(30);
        for (int i = 0; i < 90; i++) {
            step();
        }
        assertThat(at(play.guard).x).as("it comes through the gap").isGreaterThan(20.6f);
    }
}
