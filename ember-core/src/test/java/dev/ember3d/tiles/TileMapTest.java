package dev.ember3d.tiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.assets.ModelCopy;
import dev.ember3d.collision.Collider;
import dev.ember3d.data.SolidParts;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelException;
import dev.ember3d.scene3d.LevelNode;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.mgsx.gltf.scene3d.scene.SceneAsset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Tile map files, what they become in a world, and changes while playing (F3-109). */
class TileMapTest {

    /** A room of 4 x 3 cells with a door, a rock in it, and a bit of floor above. */
    static final String ROOM = """
            { "version": 1, "set": "tileset.test", "groups": { "f": "floor", "w": "wall", "r": "rock" }, "storeys": [
              { "cells": ["ffff", "frrf", "ffff"],
                "walls-x": ["wwww", "", "", "wwww"], "walls-z": ["w...w", "w...w", "w...w"],
                "fixed": [{ "x": 1, "z": 3, "wall": "x", "piece": "door", "turn": 180 }] },
              { "storey": 1, "x": -20, "cells": ["ff"] } ] }
            """;
    static final String MAP = """
            { "version": 4, "objects": [ { "name": "marker" } ], "tiles": [
              { "name": "house", "map": "tilemap.room", "position": [10, 1, 20], "rotation": 90 } ] }
            """;

    @TempDir
    Path folder;
    private TileAssets game;

    @AfterEach
    void close() {
        if (game != null) {
            game.close();
        }
    }

    private TileMap room(String room, List<String> problems) throws Exception {
        game = new TileAssets(folder, Map.of("tileset.test", TileAssets.SET, "tilemap.room", room, "map.m", MAP));
        return TileMap.read(game.assets, "tilemap.room", null, problems);
    }

    private TileMap room() throws Exception {
        List<String> problems = new ArrayList<>();
        TileMap map = room(ROOM, problems);
        assertThat(problems).isEmpty();
        return map;
    }

    private static int count(World world, Class<?> type) {
        IntArray all = world.family(type).entities();
        return all.size;
    }

    @Test
    void aFileIsReadIntoCellsAndWalls() throws Exception {
        TileMap map = room();
        int floor = map.group("floor");
        int wall = map.group("wall");
        assertThat(map.floor(0, 0, 0)).isEqualTo(floor);
        assertThat(map.groupName(map.floor(1, 1, 0))).isEqualTo("rock");
        assertThat(map.floor(4, 0, 0)).isZero();
        assertThat(map.floor(-20, 0, 1)).isEqualTo(floor);
        assertThat(map.wall(0, 0, TileSide.MINUS_X, 0)).isEqualTo(wall);
        assertThat(map.wall(3, 1, TileSide.PLUS_X, 0)).isEqualTo(wall);
        assertThat(map.wall(4, 1, TileSide.MINUS_X, 0)).as("the same wall from outside").isEqualTo(wall);
        assertThat(map.wall(2, 2, TileSide.PLUS_Z, 0)).isEqualTo(wall);
        assertThat(map.wall(2, 1, TileSide.PLUS_Z, 0)).isZero();
        assertThat(map.groupName(0)).isNull();
    }

    @Test
    void problemsNameTheirPlaceInTheFile() throws Exception {
        List<String> problems = new ArrayList<>();
        assertThat(room("""
                { "version": 1, "set": "tileset.test", "groups": { "f": "floor", "w": "wall", "xy": "floor",
                  "q": "lava" }, "colour": 1, "storeys": [
                  { "cells": ["fz"] }, { "storey": 2, "cells": ["w"], "walls-x": ["f"],
                    "fixed": [{ "x": 5, "piece": "door" }] } ] }
                """, problems)).isNull();
        assertThat(problems).containsExactly(
                "tilemap.room: \"xy\" in \"groups\" must be one letter, and not a dot",
                "tilemap.room: the set 'tileset.test' has no group \"lava\"",
                "tilemap.room, storey entry 1 (0): \"cells\", row 1: the letter 'z' is not in \"groups\"",
                "tilemap.room, storey entry 2 (2): \"cells\", row 1: \"wall\" is a wall and belongs on an edge",
                "tilemap.room, storey entry 2 (2): \"walls-x\", row 1: \"floor\" is no wall",
                "tilemap.room, storey entry 2 (2), fixed 1: nothing is painted at 5, 0",
                "tilemap.room: unknown key \"colour\"");
    }

    @Test
    void aSetTellsMissingModelsRolesAndNames() throws Exception {
        game = new TileAssets(folder, Map.of("tileset.bad", """
                { "version": 1, "cell": 0, "groups": [
                  { "name": "a", "kind": "wall", "pieces": [ { "role": "edge", "model": "piece.none", "turn": 45 } ] },
                  { "name": "a", "pieces": [ { "model": "piece.slab" } ] } ] }
                """, "tileset.new", "{ \"version\": 2, \"groups\": [] }"));
        List<String> problems = new ArrayList<>();
        assertThat(TileSet.read(game.assets, "tileset.bad", problems)).isNull();
        assertThat(problems).containsExactly(
                "tileset.bad: \"cell\" must be a number above 0",
                "tileset.bad, group \"a\", piece 1: the role \"edge\" is not for a wall",
                "tileset.bad, group \"a\", piece 1: \"turn\" must be a multiple of 90, or \"any\"",
                "tileset.bad, group \"a\", piece 1: 'piece.none' is no loaded model",
                "tileset.bad, group \"a\": needs a piece of the role \"straight\", which others fall back to",
                "tileset.bad, group \"a\": another group has this name");
        problems.clear();
        TileSet.read(game.assets, "tileset.new", problems);
        TileSet.read(game.assets, "tileset.none", problems);
        assertThat(problems).containsExactly("tileset.new: a tile set needs \"version\": 1",
                "'tileset.none' is no loaded tile set (type \"json\" in the manifest)");
    }

    @Test
    void aMapPlacesItsTilesAndUnloadingTakesThemAway() throws Exception {
        room();
        World world = new World(true);
        Level level = game.loader.load(world, "map.m");
        TileMap house = level.tiles("house");

        assertThat(level.tileMaps()).containsExactly(house);
        assertThat(count(world, Model.class)).as("a chunk for each storey here").isEqualTo(2);
        assertThat(level.entities().size).as("marker, two chunks, four walls with a gap, a rock").isEqualTo(9);
        int first = level.find("house 0 0,0");
        assertThat(Level.of(world, first)).isSameAs(level);
        // Turned by 90 degrees, the map's +Z is the world's +X and its +X the world's -Z.
        Vector3 at = house.centre(1, 0, 0, new Vector3());
        assertThat(at.epsilonEquals(11f, 1f, 17f, 1e-4f)).as(at.toString()).isTrue();
        assertThat(house.cellX(at.x, at.z)).isEqualTo(1);
        assertThat(house.cellZ(at.x, at.z)).isZero();
        assertThat(house.storey(1.1f)).isZero();
        assertThat(house.storey(4.1f)).isEqualTo(1);
        String drawn = world.get(first, Model.class).asset;
        BoundingBox box = game.assets.get(drawn, SceneAsset.class).scene.model.calculateBoundingBox(new BoundingBox());
        assertThat(box.max.x).isEqualTo(8.1f, org.assertj.core.api.Assertions.within(1e-3f));
        assertThat(box.max.z).isEqualTo(6.1f, org.assertj.core.api.Assertions.within(1e-3f));

        level.unload();
        assertThat(count(world, Model.class) + count(world, Collider.class)).isZero();
        assertThat(game.assets.contains(drawn)).isFalse();

        game.loader.load(world, "map.m");
        String again = world.get(world.family(Model.class).entities().first(), Model.class).asset;
        world.clear();
        assertThat(game.assets.contains(again)).as("the scene's end lets the models go").isFalse();
    }

    @Test
    void aLevelWithBadTilesLeavesNothing() throws Exception {
        List<String> problems = new ArrayList<>();
        room("{ \"version\": 1, \"set\": \"tileset.test\", \"groups\": {}, \"storeys\": [{ \"cells\": [\"f\"] }] }",
                problems);
        World world = new World(true);
        assertThatThrownBy(() -> game.loader.load(world, "map.m")).isInstanceOf(LevelException.class)
                .hasMessageContaining("map.m, tiles 1: tilemap.room, storey entry 1 (0): \"cells\", row 1");
        assertThat(count(world, Model.class)).isZero();
    }

    @Test
    void boxesAreJoinedAndTheMeshOfADoorIsKept() throws Exception {
        TileMap map = room();
        List<String> navs = new ArrayList<>();
        List<SolidParts> parts = new ArrayList<>();
        map.solids(0f, 0f, 8f, 6f, (nav, part, pose) -> {
            navs.add(nav);
            parts.add(part);
        });
        assertThat(navs).containsExactly("walk", "block");
        assertThat(parts.get(0).boxes()).as("floors: a row, both sides of the rock, a row").hasSize(4 * 6)
                .startsWith(4f, -0.1f, 1f, 4f, 0.1f, 1f);
        assertThat(parts.get(1).boxes()).as("the rock, a wall, two beside the door, two along Z").hasSize(6 * 6);
        assertThat(parts.get(1).indices()).hasSize(36);
        assertThat(parts.get(1).boxes()).startsWith(4f, 1f, 3f, 2f, 1f, 1f);
        assertThat(new SolidParts(parts.get(1).boxes(), new float[0], new int[0]).boxes())
                .containsSequence(4f, 1.5f, 0f, 4.1f, 1.5f, 0.1f);

        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                map.setFloor(x, z, 5, map.group("grass"));
            }
        }
        int[] boxes = {0};
        map.solids(0f, 0f, 8f, 6f, (nav, part, pose) -> {
            if (nav.equals("ignore")) {
                boxes[0] += part.boxes().length;
                assertThat(pose.getTranslation(new Vector3()).y).isEqualTo(15f);
            }
        });
        assertThat(boxes[0]).as("a full chunk is one box").isEqualTo(6);
    }

    @Test
    void aChangeRemakesOnlyItsChunksAndCostsNothingAfterwards() throws Exception {
        room();
        World world = new World(true);
        Level level = game.loader.load(world, "map.m");
        TileMap house = level.tiles("house");
        int chunk = level.find("house 0 0,0");
        String other = world.get(level.find("house 1 -2,0"), Model.class).asset;
        String before = world.get(chunk, Model.class).asset;
        int unloads = game.assets.unloads();
        int entities = level.entities().size;

        house.setWall(1, 0, TileSide.MINUS_Z, 0, 0);
        assertThat(house.waiting()).isEqualTo(1);
        assertThat(house.update(0L)).isFalse();

        assertThat(world.get(chunk, Model.class).asset).isNotEqualTo(before);
        assertThat(game.assets.contains(before)).isFalse();
        assertThat(game.assets.unloads()).isEqualTo(unloads + 1);
        assertThat(world.get(level.find("house 1 -2,0"), Model.class).asset).isEqualTo(other);
        assertThat(level.entities().size).as("one wall is two now").isEqualTo(entities + 1);
        for (int i = 0; i < 20; i++) {
            house.setWall(1, 0, TileSide.MINUS_Z, 0, i % 2 == 0 ? house.group("wall") : 0);
            house.update(0L);
        }
        assertThat(level.entities().size).as("names are used again").isEqualTo(entities + 1);

        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = Long.MAX_VALUE;
        for (int batch = 0; batch < 4; batch++) {
            long start = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 1_000; i++) {
                house.update(0L);
                house.floor(i & 7, 1, 0);
                house.wall(i & 7, 1, TileSide.PLUS_X, 0);
                house.cellX(i, 3f);
            }
            allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - start);
        }
        assertThat(allocated).as("bytes over 1,000 frames without changes").isZero();
    }

    @Test
    void aPieceSetWhilePlayingBringsItsPrefabWhichStaysUntilThePlaceIsPaintedAgain() throws Exception {
        List<String> problems = new ArrayList<>();
        game = new TileAssets(folder, Map.of("tileset.test", TileAssets.SET.replace("\"name\": \"door\", ",
                "\"name\": \"door\", \"prefab\": \"prefab.leaf\", "), "tilemap.room", ROOM, "map.m", MAP,
                "prefab.leaf", "{ \"version\": 1, \"components\": {} }"));
        World world = new World(true);
        TileMap map = game.loader.load(world, "map.m").tiles("house");
        int before = world.entityCount();
        map.setWall(5, 5, TileSide.MINUS_X, 0, map.group("wall"));
        map.setPiece(5, 5, TileSide.MINUS_X, 0, "door", 2);
        assertThat(map.prefabs()).containsExactly("prefab.leaf");
        map.update(Long.MAX_VALUE);
        int leaf = leaf(world);
        assertThat(leaf).isNotEqualTo(World.NONE);
        Transform t = world.get(leaf, Transform.class);
        Vector3 middle = map.centre(5, 5, 0, new Vector3());
        assertThat(t.position.dst(middle)).as("on the edge").isEqualTo(1f,
                org.assertj.core.api.Assertions.within(1e-3f));

        map.setFloor(8, 8, 0, map.group("floor"));
        map.update(Long.MAX_VALUE);
        assertThat(world.isAlive(leaf)).as("it may stand open").isTrue();

        map.setWall(5, 5, TileSide.MINUS_X, 0, 0);
        map.update(Long.MAX_VALUE);
        assertThat(world.isAlive(leaf)).isFalse();
        assertThat(world.entityCount()).isGreaterThanOrEqualTo(before);
        assertThatThrownBy(() -> map.setPiece(5, 5, TileSide.MINUS_X, 0, "door", 0)).hasMessageContaining("Nothing");
        assertThatThrownBy(() -> map.setPiece(8, 8, null, 0, "hatch", 0)).hasMessageContaining("hatch");
    }

    /** The entity of a prefab that a piece brought, which has no more than a place. */
    private static int leaf(World world) {
        IntArray all = new IntArray();
        world.entities(all);
        for (int i = all.size - 1; i >= 0; i--) {
            LevelNode node = world.get(all.get(i), LevelNode.class);
            if (node != null && node.node.contains("prefab.leaf")) {
                return all.get(i);
            }
        }
        return World.NONE;
    }

    @Test
    void wrongGroupsAndTiltedMapsAreRefused() throws Exception {
        TileMap map = room();
        assertThatThrownBy(() -> map.setFloor(0, 0, 0, map.group("wall"))).hasMessageContaining("use setWall");
        assertThatThrownBy(() -> map.setWall(0, 0, TileSide.PLUS_X, 0, map.group("rock")))
                .hasMessage("The group \"rock\" is no wall");
        assertThatThrownBy(() -> map.setFloor(0, 0, 0, 9)).hasMessageContaining("groups 1 to 4");
        assertThatThrownBy(() -> map.setFloor(9000, 0, 0, 1)).hasMessageContaining("further than 8000");
        List<String> problems = new ArrayList<>();
        assertThat(TileMap.read(game.assets, "tilemap.room", new Matrix4().rotate(Vector3.X, 5f), problems)).isNull();
        assertThat(TileMap.read(game.assets, "tilemap.room", new Matrix4().scl(2f), problems)).isNull();
        assertThat(problems).hasSize(2);
    }

    @Test
    void copiesOfModelsBecomeOneMeshSplitWhereIndicesEnd() throws Exception {
        room();
        List<ModelCopy> copies = new ArrayList<>();
        for (int i = 0; i < 9000; i++) {
            copies.add(new ModelCopy("piece.slab", new Matrix4().translate(i, 2f, 0f)));
        }
        game.assets.createModel("merged", copies, true);
        SceneAsset asset = game.assets.get("merged", SceneAsset.class);
        assertThat(asset.scene.model.meshes.size).as("72,000 vertices").isEqualTo(2);
        Mesh mesh = asset.scene.model.meshes.first();
        assertThat(mesh.getNumVertices()).isEqualTo(8191 * 8);
        BoundingBox box = asset.scene.model.calculateBoundingBox(new BoundingBox());
        assertThat(box.max.x).isEqualTo(9000f);
        assertThat(box.min.y).isEqualTo(1.9f);
        assertThatThrownBy(() -> game.assets.createModel("empty", List.of(), false))
                .hasMessageContaining("nothing to merge");
        assertThatThrownBy(() -> game.assets.updateModel("merged", TileAssets.box(1f, 1f, 1f)))
                .hasMessageContaining("cannot be rewritten");
    }

    /** The golden file is compared on every machine; TILES_GOLDEN=write in the environment renews it. */
    @Test
    void theSameMapGivesTheSamePiecesEverywhere() throws Exception {
        TileMapFile file;
        room();
        file = TileMapFile.read(game.assets, "tilemap.room", new ArrayList<>());
        for (int i = 0; i < 700; i++) {
            int x = i % 29 - 9;
            int z = i / 29 - 7;
            if (TileRules.hash(x, z, 9, 9) % 4 != 0) {
                file.grid.set(TileGrid.CELLS, x, z, 2, 1);
            }
            if (TileRules.hash(x, z, 9, 8) % 3 == 0) {
                file.grid.set(1 + (i & 1), x, z, 2, 2);
            }
        }
        TileRules rules = new TileRules(file.set, file.grid);
        StringBuilder text = new StringBuilder();
        for (int storey = 0; storey < 3; storey++) {
            for (int layer = 0; layer < 4; layer++) {
                for (int z = -8; z < 18; z++) {
                    for (int x = -20; x < 21; x++) {
                        if (layer == 0) {
                            rules.cell(x, z, storey);
                        } else if (layer == 3) {
                            rules.post(x, z, storey);
                        } else {
                            rules.wall(layer, x, z, storey);
                        }
                        text.append(rules.piece == null ? ".."
                                : (char) ('a' + rules.group.pieces.indexOf(rules.piece)) + "" + rules.turn);
                    }
                    text.append('\n');
                }
            }
        }
        Path golden = Path.of("src/test/resources/tiles/golden.txt");
        if ("write".equals(System.getenv("TILES_GOLDEN"))) {
            Files.createDirectories(golden.getParent());
            Files.writeString(golden, text);
        }
        assertThat(text.toString()).isEqualTo(Files.readString(golden).replace("\r", ""));
    }
}
