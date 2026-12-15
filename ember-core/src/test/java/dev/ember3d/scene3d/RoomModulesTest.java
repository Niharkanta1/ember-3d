package dev.ember3d.scene3d;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Room modules read from glTF (F3-035) with the rooms in {@code assets-test/rooms/} (made by demo-empty's
 * make_room.py), and loaded with {@link LevelLoader} on the grid.
 */
class RoomModulesTest {

    private static final float CELL = 12f;
    private static final FileHandleResolver RESOLVER =
            path -> Gdx.files.internal(path.startsWith("assets-test/") ? path : "assets-test/" + path);
    private static final String MANIFEST = """
            { "version": 1, "assets": [
              { "id": "room.cross", "path": "rooms/room-cross.gltf", "type": "model", "group": "rooms" },
              { "id": "room.hall", "path": "rooms/room-hall.gltf", "type": "model", "group": "rooms" },
              { "id": "room.bad", "path": "rooms/room-bad.gltf", "type": "model", "group": "rooms" },
              { "id": "room.badSockets", "path": "rooms/room-bad-sockets.gltf", "type": "model", "group": "rooms" },
              { "id": "map.den", "path": "maps/den.map.json", "type": "json", "group": "rooms" },
              { "id": "level.test", "path": "levels/level-test.gltf", "type": "model", "group": "rooms" },
              { "id": "prefab.box", "path": "prefabs/box3d.json", "type": "json", "group": "rooms" },
              { "id": "room.later", "path": "models/column.gltf", "type": "model", "group": "later" }
            ] }
            """;

    private GdxAssets assets;
    private RoomModules modules;

    @BeforeAll
    static void headlessLibgdx() {
        HeadlessGdx.install();
    }

    @AfterAll
    static void clearLibgdx() {
        HeadlessGdx.clear();
    }

    @BeforeEach
    void load() {
        assets = new GdxAssets(AssetManifest.parse(MANIFEST, "test manifest"), RESOLVER);
        assets.loadGroup("rooms").finish();
        modules = new RoomModules(assets, CELL);
    }

    @AfterEach
    void tearDown() {
        assets.dispose();
    }

    // ---- criterion 1: the room node ----

    @Test
    void theRoomNodeGivesRoleFootprintWeightAndTags() {
        RoomModule cross = modules.get("room.cross");

        assertThat(cross.asset()).isEqualTo("room.cross");
        assertThat(cross.role()).isEqualTo("normal");
        assertThat(cross.width()).isEqualTo(1);
        assertThat(cross.depth()).isEqualTo(1);
        assertThat(cross.weight()).isEqualTo(2f);
        assertThat(cross.tags()).containsExactly("cave", "small");   // trimmed, without the repeat
        assertThat(cross.hasTag("small")).isTrue();
        assertThat(cross.hasTag("large")).isFalse();
        assertThatThrownBy(() -> cross.tags().add("x")).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void weightAndTagsHaveDefaults() {
        RoomModule hall = modules.get("room.hall");

        assertThat(hall.width()).isEqualTo(2);
        assertThat(hall.depth()).isEqualTo(1);
        assertThat(hall.weight()).isEqualTo(1f);
        assertThat(hall.tags()).isEmpty();
    }

    // ---- criterion 2: sockets ----

    @Test
    void socketsOnEverySideAreFoundFromTheirPoseInFileOrder() {
        RoomModule cross = modules.get("room.cross");

        assertThat(cross.socketCount()).isEqualTo(4);
        assertThat(cross.socket(0)).isEqualTo(new RoomSocket(0, 0, 0, RoomGrid.PLUS_Z, "door", 0f, "door-n"));
        assertThat(cross.socket(1)).isEqualTo(new RoomSocket(1, 0, 0, RoomGrid.PLUS_X, "door.small", 2f, "door-e"));
        assertThat(cross.socket(2)).isEqualTo(new RoomSocket(2, 0, 0, RoomGrid.MINUS_Z, "door", 0f, "door-s"));
        assertThat(cross.socket(3)).isEqualTo(new RoomSocket(3, 0, 0, RoomGrid.MINUS_X, "door", 0f, "door-w"));
        assertThat(cross.socketAt(0, 0, RoomGrid.PLUS_X).node()).isEqualTo("door-e");
    }

    @Test
    void socketsOfAMultiCellRoomUnderATurnedParent() {
        RoomModule hall = modules.get("room.hall");

        assertThat(hall.socketCount()).isEqualTo(2);
        assertThat(hall.socket(0)).isEqualTo(new RoomSocket(0, 0, 0, RoomGrid.MINUS_X, "door", 3f, "door-west"));
        assertThat(hall.socket(1)).isEqualTo(new RoomSocket(1, 1, 0, RoomGrid.MINUS_Z, "door", 0f, "door-north"));
        assertThat(hall.socketAt(1, 0, RoomGrid.MINUS_Z)).isSameAs(hall.socket(1));
        assertThat(hall.socketAt(0, 0, RoomGrid.MINUS_Z)).isNull();
    }

    // ---- criterion 3: problems ----

    @Test
    void roomNodeProblemsAreReportedTogether() {
        RoomModuleException e = catchThrowableOfType(RoomModuleException.class, () -> modules.get("room.bad"));

        List<String> problems = e.problems();
        assertThat(problems).allMatch(p -> p.startsWith("room.bad"));
        assertThat(problems).anyMatch(p -> p.contains("\"room-2\"") && p.contains("already the room node"));
        assertThat(problems).anyMatch(p -> p.contains("\"both\"") && p.contains("both the room node and a socket"));
        assertThat(problems).anyMatch(p -> p.contains("node \"room\"") && p.contains("\"room\" must be a role"));
        assertThat(problems).anyMatch(p -> p.contains("\"width\" must be a whole number") && p.contains("was 0"));
        assertThat(problems).anyMatch(p -> p.contains("\"depth\" must be a whole number")
                && p.contains("was \"two\""));
        assertThat(problems).anyMatch(p -> p.contains("\"weight\" must be a number above 0"));
        assertThat(problems).anyMatch(p -> p.contains("\"tags\" must be text"));
        assertThat(problems).anyMatch(p -> p.contains("\"empty-tag\"") && p.contains("must be a tag"));
        assertThat(problems).anyMatch(p -> p.contains("\"bad-width\"") && p.contains("must be metres"));
        assertThat(problems).hasSize(9);
        assertThat(e.getMessage()).contains("Room module 'room.bad' is invalid");
    }

    @Test
    void socketPlacementProblemsNameTheEdge() {
        RoomModuleException e = catchThrowableOfType(RoomModuleException.class,
                () -> modules.get("room.badSockets"));

        List<String> problems = e.problems();
        assertThat(problems).anyMatch(p -> p.contains("\"off-middle\"")
                && p.contains("0.40 m from the middle of the nearest outer edge (cell 0, 0, side +Z)"));
        assertThat(problems).anyMatch(p -> p.contains("\"inward\"") && p.contains("must point out of the room")
                && p.contains("180 degrees off"));
        assertThat(problems).anyMatch(p -> p.contains("\"inner\"") && p.contains("m from the middle"));
        assertThat(problems).anyMatch(p -> p.contains("\"dup-b\"") && p.contains("\"dup-a\" is on the same edge")
                && p.contains("cell 1, 0, side +Z"));
        assertThat(problems).anyMatch(p -> p.contains("\"tilted\"") && p.contains("15 degrees off"));
        assertThat(problems).hasSize(5);
    }

    @Test
    void aFileWithoutARoomNodeIsNotAModule() {
        RoomModuleException e = catchThrowableOfType(RoomModuleException.class, () -> modules.get("level.test"));

        assertThat(e.problems()).containsExactly("level.test: no node has the \"room\" property");
    }

    @Test
    void misuseThrowsIllegalArgument() {
        assertThatThrownBy(() -> modules.get("room.later")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not loaded");
        assertThatThrownBy(() -> modules.get("room.none")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("room.none");
        assertThatThrownBy(() -> modules.get("prefab.box")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("prefab.box");
        assertThatThrownBy(() -> new RoomModules(assets, 0f)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cellSize");
    }

    // ---- maps (F3-059) ----

    private static String object(String name, String pose, String properties) {
        return "{ \"name\": \"" + name + "\", " + pose + " \"properties\": { " + properties + " } }";
    }

    private static JsonValue map(String base, String... objects) {
        return new JsonReader().parse("{ \"version\": 1, " + (base == null ? "" : "\"base\": \"" + base + "\", ")
                + "\"objects\": [ " + String.join(", ", objects) + " ] }");
    }

    private static final String ROOM = object("room", "",
            "\"room\": \"normal\", \"width\": 2, \"depth\": 1, \"weight\": 0.5, \"tags\": \"small, cave\"");

    @Test
    void aMapAssetIsARoomLikeAnyOther() {
        RoomModule den = modules.get("map.den");

        assertThat(den.asset()).isEqualTo("map.den");
        assertThat(den.role()).isEqualTo("normal");
        assertThat(den.width()).isEqualTo(2);
        assertThat(den.depth()).isEqualTo(1);
        assertThat(den.weight()).isEqualTo(0.5f);
        assertThat(den.tags()).containsExactly("small", "cave");
        assertThat(den.socketCount()).isEqualTo(2);
        assertThat(den.socket(0)).isEqualTo(new RoomSocket(0, 0, 0, RoomGrid.PLUS_Z, "door", 0f, "door-1"));
        assertThat(den.socket(1)).isEqualTo(new RoomSocket(1, 1, 0, RoomGrid.PLUS_X, "door", 2f, "door-2"));
        assertThat(modules.get("map.den")).isSameAs(den);
    }

    @Test
    void theBaseIsPartOfTheRoomAndItsRoomNodeCanBeReplaced() {
        RoomModule same = modules.read("map.x", map("room.cross"));
        assertThat(same.asset()).isEqualTo("map.x");
        assertThat(same.weight()).isEqualTo(2f);
        assertThat(same.socketCount()).isEqualTo(4);

        RoomModule boss = modules.read("map.x", map("room.cross",
                object("room", "", "\"room\": \"boss\", \"width\": 1, \"depth\": 1")));
        assertThat(boss.role()).isEqualTo("boss");
        assertThat(boss.weight()).isEqualTo(1f);
        assertThat(boss.tags()).isEmpty();
        assertThat(boss.socketCount()).isEqualTo(4);
    }

    @Test
    void problemsOfAMapNameItsObjects() {
        RoomModuleException e = catchThrowableOfType(RoomModuleException.class, () -> modules.read("map.x",
                map("room.cross", ROOM,
                        object("room-2", "", "\"room\": \"normal\", \"width\": 1, \"depth\": 1"),
                        object("door-1", "\"position\": [0, 0, 6],", "\"socket\": \"door\""),
                        object("door-2", "\"position\": [12, 0, 5],", "\"socket\": \"door\""),
                        object("door-3", "\"position\": [12, 0, -6],", "\"socket\": \"door\""),
                        object("door-4", "\"position\": [1, 2],", "\"socket\": \"door\""))));

        assertThat(e.problems()).anyMatch(p -> p.startsWith("map.x, object \"room-2\"") && p.contains("already"));
        assertThat(e.problems()).anyMatch(p -> p.startsWith("map.x, object \"door-1\"")
                && p.contains("\"door-n\" is on the same edge"));
        assertThat(e.problems()).anyMatch(p -> p.startsWith("map.x, object \"door-2\"") && p.contains("1.00 m from"));
        assertThat(e.problems()).anyMatch(p -> p.startsWith("map.x, object \"door-3\"") && p.contains("180 degrees"));
        assertThat(e.problems()).as("a skipped socket is not missed")
                .anyMatch(p -> p.startsWith("map.x, object \"door-4\"") && p.contains("position"));
        assertThat(e.problems()).as("the base's door inside the larger room")
                .anyMatch(p -> p.startsWith("room.cross, node \"door-e\""));
    }

    @Test
    void whatIsNoRoomSaysWhy() {
        assertThat(catchThrowableOfType(RoomModuleException.class, () -> modules.read("map.x", map(null))).problems())
                .containsExactly("map.x: no object has the \"room\" property");
        assertThat(catchThrowableOfType(RoomModuleException.class, () -> modules.read("map.x", map("room.none", ROOM)))
                .problems()).singleElement().asString().startsWith("map.x, base: ").contains("room.none");
        assertThat(catchThrowableOfType(RoomModuleException.class,
                () -> modules.read("map.x", new JsonReader().parse("{ \"version\": 2, \"objects\": [] }"))).problems())
                .singleElement().asString().contains("version 2");
    }

    // ---- criterion 4: the cache ----

    @Test
    void getCachesUntilInvalidatedOrCleared() {
        RoomModule first = modules.get("room.cross");
        assertThat(modules.get("room.cross")).isSameAs(first);

        modules.invalidate("room.cross");
        RoomModule second = modules.get("room.cross");
        assertThat(second).isNotSameAs(first);
        assertThat(second.socket(1)).isEqualTo(first.socket(1));

        RoomModule hall = modules.get("room.hall");
        modules.clear();
        assertThat(modules.get("room.cross")).isNotSameAs(second);
        assertThat(modules.get("room.hall")).isNotSameAs(hall);
    }

    // ---- criterion 6: loading on the grid ----

    @Test
    void loadedSocketMarkersSitWhereSocketPoseSaysForEveryTurn() {
        World world = new World(true);
        PrefabLibrary prefabs = new PrefabLibrary(new ComponentRegistry()
                .register(LevelNode.class, LevelNode::new)
                .register(SpawnPoint.class, SpawnPoint::new), assets, new DefaultEventBus(true));
        LevelLoader loader = new LevelLoader(assets, prefabs);
        RoomModule hall = modules.get("room.hall");
        Matrix4 at = new Matrix4();
        Vector3 expected = new Vector3();
        Vector3 actual = new Vector3();
        for (int q = 0; q < 4; q++) {
            Level level = loader.load(world, hall.asset(), RoomGrid.placement(3, -2, q, CELL, at));
            for (int i = 0; i < hall.socketCount(); i++) {
                RoomSocket socket = hall.socket(i);
                int side = RoomGrid.socketPose(socket, 3, -2, q, CELL, expected);
                int marker = level.find(socket.node());
                world.transforms().getWorldPosition(marker, actual);
                assertThat(actual.dst(expected)).as("turn %d, %s", q, socket.node()).isLessThan(0.001f);
                // The marker's +Z points out through the world side.
                Vector3 forward = new Vector3(0, 0, 1).mul(world.get(marker, Transform.class).rotation);
                assertThat(forward.x).isCloseTo(RoomGrid.stepX(side), within(1e-4f));
                assertThat(forward.z).isCloseTo(RoomGrid.stepZ(side), within(1e-4f));
            }
            int room = level.find("room");
            assertThat(world.transforms().getWorldPosition(room, actual).dst(3 * CELL, 0, -2 * CELL))
                    .isLessThan(0.001f);
            level.unload();
        }
    }
}
