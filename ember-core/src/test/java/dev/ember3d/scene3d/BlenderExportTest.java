package dev.ember3d.scene3d;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.collision.Collider;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.render.Outline;
import dev.ember3d.render.PointLight;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The Blender add-on's exported sample scenes (F3-037), loaded by the engine. Skipped unless
 * {@code -Dember.blenderExport=<folder>} names a folder written by {@code tools/blender-addon/tests/run_tests.py};
 * run it with {@code gradlew :tools:blender-addon:blenderCheck -Pblender=<path to blender>}.
 *
 * <p>The error samples were exported without the add-on's checks; each must be refused here with the problem the
 * add-on reported, so the add-on never passes what the engine refuses.
 */
class BlenderExportTest {

    private static final float CELL = 12f;
    private static String folder;

    /** The components the samples use: the engine's, plus the level markers. Also writes the add-on's schema. */
    public static final class Components implements ComponentSetup {
        @Override
        public void register(ComponentRegistry registry) {
            registry.register(LevelNode.class, LevelNode::new).register(SpawnPoint.class, SpawnPoint::new);
        }
    }

    private GdxAssets assets;
    private LevelLoader loader;
    private World world;

    @BeforeAll
    static void headlessLibgdx() {
        folder = System.getProperty("ember.blenderExport");
        Assumptions.assumeTrue(folder != null && !folder.isBlank(), "no -Dember.blenderExport folder");
        HeadlessGdx.install();
    }

    @AfterAll
    static void clearLibgdx() {
        if (folder != null && !folder.isBlank()) {
            HeadlessGdx.clear();
        }
    }

    @BeforeEach
    void load() {
        FileHandleResolver resolver = path -> Gdx.files.absolute(folder + "/" + path);
        FileHandle manifest = Gdx.files.absolute(folder + "/manifest.json");
        assets = new GdxAssets(AssetManifest.parse(manifest.readString("UTF-8"), manifest.path()), resolver);
        assets.loadGroup("samples").finish();
        assets.loadGroup("errors").finish();
        ComponentRegistry registry = new ComponentRegistry();
        new Components().register(registry);
        loader = new LevelLoader(assets, new PrefabLibrary(registry, assets, new DefaultEventBus(true)));
        world = new World(true);
    }

    @AfterEach
    void tearDown() {
        assets.dispose();
    }

    @Test
    void theLevelSampleLoadsWithEveryMarker() {
        Level level = loader.load(world, "level.room");

        assertThat(level.problems()).isEmpty();
        int crate = level.find("crate-1");
        assertThat(world.get(crate, Outline.class).width).isEqualTo(3f);
        assertThat(level.spawnPoints("player", new IntArray()).size).isEqualTo(1);
        int column = level.find("column");
        assertThat(world.get(column, Collider.class).shape).isEqualTo(Collider.Shape.CIRCLE);
        assertThat(world.get(column, Outline.class).width).isEqualTo(2f);
        assertThat(world.get(level.find("wall-n"), Collider.class).shape).isEqualTo(Collider.Shape.BOX);
        Collider zone = world.get(level.find("zone"), Collider.class);
        assertThat(zone.trigger).isTrue();
        assertThat(zone.shape).isEqualTo(Collider.Shape.BOX);
        assertThat(world.get(level.find("lamp"), PointLight.class).intensity).isEqualTo(25f);   // Blender's Power, RAW
        // A cube sized by object scale and turned 30 degrees in Blender: glTF scale (1.5, 0.25, 0.5).
        Transform slab = world.get(level.find("slab"), Transform.class);
        assertThat(slab.scale.x).isCloseTo(1.5f, within(1e-4f));
        assertThat(slab.scale.y).isCloseTo(0.25f, within(1e-4f));
        assertThat(slab.scale.z).isCloseTo(0.5f, within(1e-4f));
        assertThat(slab.rotation.getYaw()).isCloseTo(30f, within(0.01f));
        Matrix4 m = world.transforms().getWorldMatrix(level.find("slab"), new Matrix4());
        Vector3 corner = new Vector3(1, 1, 1).mul(m);   // the mesh's (1, 1, 1) corner
        Vector3 expected = new Vector3(1.5f, 0.25f, 0.5f).rotate(Vector3.Y, 30f).add(-3, 0.25f, 3);
        assertThat(corner.dst(expected)).isLessThan(1e-3f);
    }

    @Test
    void theHallSampleIsARoomModuleThatLoadsAtEveryTurn() {
        RoomModule hall = new RoomModules(assets, CELL).get("room.hall");

        assertThat(hall.width()).isEqualTo(2);
        assertThat(hall.depth()).isEqualTo(1);
        assertThat(hall.weight()).isEqualTo(2f);
        assertThat(hall.tags()).containsExactly("hall", "small");
        assertThat(hall.socketAt(0, 0, 3).node()).isEqualTo("socket-w");
        assertThat(hall.socketAt(1, 0, 1).node()).isEqualTo("socket-e");
        assertThat(hall.socketAt(1, 0, 1).width()).isEqualTo(2.5f);
        Matrix4 at = new Matrix4();
        for (int q = 0; q < 4; q++) {
            Level level = loader.load(world, hall.asset(), RoomGrid.placement(2, -1, q, CELL, at));
            assertThat(level.problems()).isEmpty();
            assertThat(world.get(level.find("crate-1"), Outline.class).width).isEqualTo(3f);
            level.unload();
        }
    }

    @Test
    void theCrossSampleHasASocketOnEverySide() {
        RoomModule cross = new RoomModules(assets, CELL).get("room.cross");

        assertThat(cross.socketCount()).isEqualTo(4);
        for (int side = 0; side < 4; side++) {
            assertThat(cross.socketAt(0, 0, side)).as("side %d", side).isNotNull();
        }
    }

    @Test
    void theEngineRefusesEveryLevelErrorSampleWithTheAddOnsProblem() {
        refusedLevel("error.badPrefab", "crate-1", "prefab.crat");
        refusedLevel("error.badComponent", "crate-1", "Glow");
        refusedLevel("error.badField", "crate-1", "widht");
        refusedLevel("error.badValue", "crate-1", "expected a number");
        refusedLevel("error.badEnum", "wall", "SQUARE");
        refusedLevel("error.badCollider", "wall", "collider must be \"box\" or \"circle\"");
    }

    @Test
    void theEngineRefusesEveryRoomErrorSampleWithTheAddOnsProblem() {
        refusedRoom("error.roomOffEdge", "0.40 m from the middle of the nearest outer edge");
        refusedRoom("error.roomFacingIn", "must point out of the room");
        refusedRoom("error.roomTwoRooms", "is already the room node");
        refusedRoom("error.roomSameEdge", "is on the same edge");
    }

    private void refusedLevel(String id, String node, String words) {
        LevelException e = catchThrowableOfType(LevelException.class, () -> loader.load(world, id));
        assertThat(e).as(id).isNotNull();
        assertThat(e.problems()).as(id).anySatisfy(p -> assertThat(p).contains("\"" + node + "\"").contains(words));
    }

    private void refusedRoom(String id, String words) {
        RoomModuleException e = catchThrowableOfType(RoomModuleException.class,
                () -> new RoomModules(assets, CELL).get(id));
        assertThat(e).as(id).isNotNull();
        List<String> problems = e.problems();
        assertThat(problems).as(id).anySatisfy(p -> assertThat(p).contains(words));
    }
}
