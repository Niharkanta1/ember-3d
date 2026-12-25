package dev.ember3d.scene3d;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.assets.ModelGeometry;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.Mover;
import dev.ember3d.collision.RayHit;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.LevelWord;
import dev.ember3d.data.MeshRef;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.data.SolidParts;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.render.Model;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Greybox shapes in maps of version 6 (F3-170, part 1): drawn, solid, shared and released. */
class ShapeLevelTest {

    /** As {@code body} of the physics, and remembers. */
    private static final class Word implements LevelWord {
        final Map<Integer, SolidParts> solid = new HashMap<>();
        final Map<Integer, MeshRef> said = new HashMap<>();

        @Override
        public String key() {
            return "body";
        }

        @Override
        public List<String> values() {
            return List.of("static", "dynamic");
        }

        @Override
        public String apply(World world, int entity, MeshRef mesh, String value) {
            said.put(entity, mesh);
            return null;
        }

        @Override
        public void applySolid(World world, int entity, SolidParts parts) {
            solid.put(entity, parts);
        }
    }

    private static final String BOX = "'shape': { 'kind': 'box', 'size': [4, 1, 2] }";
    private static final String WALL = "'shape': { 'kind': 'wall', 'size': [6, 3, 0.2], 'openings': "
            + "[{ 'at': [1, 0], 'size': [1, 2], 'prefab': 'prefab.door' }] }";

    @TempDir
    Path folder;
    private final World world = new World(true);
    private final Word word = new Word();
    private GdxAssets assets;
    private LevelLoader loader;

    @BeforeEach
    void open() throws Exception {
        HeadlessGdx.install();
        Files.writeString(folder.resolve("door.json"), "{ \"version\": 1, \"components\": { \"Transform\": {} } }");
        assets = new GdxAssets(AssetManifest.parse("""
                { "version": 1, "assets": [
                  { "id": "prefab.door", "path": "door.json", "type": "prefab", "group": "all" } ] }
                """, "test"), path -> Gdx.files.absolute(folder.resolve(path).toString()));
        assets.loadGroup("all").finish();
        ComponentRegistry registry = new ComponentRegistry();
        registry.registerLevelWord(word);
        loader = new LevelLoader(assets, new PrefabLibrary(registry, assets, new DefaultEventBus(true)));
    }

    @AfterEach
    void close() {
        world.clear();
        assets.dispose();
    }

    private static JsonValue map(int version, String... objects) {
        return new JsonReader().parse(("{ 'version': " + version + ", 'objects': [" + String.join(",", objects)
                + "] }").replace('\'', '"'));
    }

    private Level load(String... objects) {
        return loader.loadData(world, "map.test", map(6, objects));
    }

    @Test
    void equalShapesShareAModelThatGoesWithTheLevel() {
        Level level = load("{ 'name': 'a', " + BOX + " }", "{ 'name': 'b', 'position': [9, 0, 0], " + BOX + " }",
                "{ 'name': 'c', 'shape': { 'kind': 'box', 'size': [4, 1, 3] } }");
        Model a = world.get(level.find("a"), Model.class);
        String id = a.asset;
        String other = world.get(level.find("c"), Model.class).asset;
        assertThat(a.fixed).isTrue();
        assertThat(world.get(level.find("b"), Model.class).asset).isEqualTo(id).isNotEqualTo(other);
        assertThat(level.shape(level.find("a")).toString()).isEqualTo("box 4 x 1 x 2 m");
        Level second = loader.loadData(world, "map.test", map(6, "{ 'name': 'x', " + BOX + " }"));
        assertThat(world.get(second.find("x"), Model.class).asset).as("each level has its own").isNotEqualTo(id);
        level.unload();
        assertThat(assets.contains(id)).isFalse();
        assertThat(assets.contains(other)).isFalse();
        String last = world.get(second.find("x"), Model.class).asset;
        assertThat(assets.contains(last)).isTrue();
        world.clear();
        assertThat(assets.contains(last)).as("a scene's end").isFalse();
    }

    @Test
    void theyAreSolidWithoutAWord() {
        Level level = load("{ 'name': 'box', 'scale': [1, 2, 1], " + BOX + " }",
                "{ 'name': 'air', 'collider': 'none', " + BOX + " }",
                "{ 'name': 'unseen', 'seen': false, " + BOX + " }",
                "{ 'name': 'crate', 'body': 'dynamic', " + BOX + " }");
        int box = level.find("box");
        assertThat(word.solid.get(box).boxes()).containsExactly(0f, 0.5f, 0f, 2f, 0.5f, 1f);
        Collider c = world.get(box, Collider.class);
        assertThat(c.halfX).isEqualTo(2f);
        assertThat(c.maxY).as("twice as high").isCloseTo(2f, within(0.01f));
        int air = level.find("air");
        assertThat(world.has(air, Model.class)).isTrue();
        assertThat(world.has(air, Collider.class)).isFalse();
        assertThat(word.solid).doesNotContainKey(air);
        assertThat(level.isAir(air)).isTrue();
        assertThat(level.isAir(box)).isFalse();
        int unseen = level.find("unseen");
        assertThat(world.has(unseen, Model.class)).isFalse();
        assertThat(word.solid).containsKey(unseen);
        int crate = level.find("crate");
        assertThat(word.solid).doesNotContainKey(crate);
        assertThat(word.said.get(crate).model()).isEqualTo(world.get(crate, Model.class).asset);
        assertThat(ModelGeometry.read(assets, word.said.get(crate).model()).indices).hasSize(36);
    }

    @Test
    void aWallHasItsSolidPartsAndTheDoorInItsOpening() {
        Level level = load("{ 'name': 'wall', 'position': [10, 1, 5], 'rotation': [90, 0, 0], " + WALL + " }");
        int door = level.find("wall opening 1");
        Vector3 at = world.get(door, Transform.class).position;
        assertThat(at.dst(10f, 1f, 4f)).as("X of a wall turned by 90 degrees is -Z: %s", at).isLessThan(1e-4f);
        assertThat(world.get(door, Transform.class).rotation.getYaw()).isCloseTo(90f, within(0.01f));
        IntArray parts = new IntArray();
        world.transforms().getChildren(level.find("wall"), parts);
        assertThat(parts.size).isGreaterThanOrEqualTo(3);
        for (int i = 0; i < parts.size; i++) {
            assertThat(world.has(parts.get(i), Collider.class)).isTrue();
        }
        IntArray all = new IntArray(level.entities());
        level.unload();
        for (int i = 0; i < all.size; i++) {
            assertThat(world.isAlive(all.get(i))).isFalse();
        }
    }

    @Test
    void planarWalkersAndShotsAreStoppedWithoutPhysics() {
        Level level = load("{ 'name': 'wall', " + WALL + " }",
                "{ 'name': 'roof', 'position': [0, 2.5, 3], " + BOX + " }");
        Collision collision = new Collision(world, new DefaultEventBus(true));
        int walker = world.create();
        world.add(walker, new Transform()).teleport(-1f, 0f, 2f);
        Collider body = world.add(walker, new Collider());
        body.radius = 0.3f;
        body.maxY = 1.8f;
        world.add(walker, new Mover());
        collision.step();
        for (int i = 0; i < 60; i++) {
            collision.move(walker, 0f, -0.05f);
        }
        assertThat(world.get(walker, Transform.class).position.z).as("at the wall").isCloseTo(0.4f, within(0.01f));
        world.get(walker, Transform.class).teleport(1f, 0f, 2f);
        for (int i = 0; i < 80; i++) {
            collision.move(walker, 0f, -0.05f);
        }
        assertThat(world.get(walker, Transform.class).position.z).as("through the door").isLessThan(-1.5f);
        RayHit hit = new RayHit();
        world.destroy(walker);
        collision.step();
        assertThat(collision.raycast(-1f, 2f, 0f, -1f, 9f, 1f, ~0, hit)).isTrue();
        assertThat(collision.raycast(1f, 2f, 0f, -1f, 9f, 1f, ~0, hit)).as("through the door").isFalse();
        assertThat(collision.raycast(1f, 2f, 0f, -1f, 9f, 2.5f, ~0, hit)).as("above the door").isTrue();
        level.unload();
    }

    @Test
    void whatMayMoveIsNotFixed() {
        Level level = load("{ 'name': 'lift', 'set': { 'Transform.scale': [1, 1, 1] }, " + BOX + " }",
                "{ 'name': 'on', 'parent': 'lift', 'attached': true, 'position': [0, 1, 0], " + BOX + " }");
        assertThat(world.get(level.find("lift"), Model.class).fixed).isFalse();
        assertThat(world.get(level.find("on"), Model.class).fixed).isFalse();
    }

    @Test
    void mistakesNameTheObjectAndLeaveNoModel() {
        assertThatThrownBy(() -> load("{ 'name': 'a', " + BOX + " }",
                "{ 'name': 'b', 'shape': { 'kind': 'box', 'size': [1, 1, 1], 'material': 'material.none' } }"))
                .isInstanceOfSatisfying(LevelException.class, e -> assertThat(e.problems()).singleElement().asString()
                        .contains("object \"b\"", "'material.none'", "ember.greybox.floor"));
        assertThat(assets.contains("shapes/map.test/0")).isFalse();
        assertThat(problems(5, "{ 'name': 'a', " + BOX + " }")).singleElement().asString()
                .contains("\"shape\" needs version 6");
        assertThat(problems(6, "{ 'name': 'a', 'model': 'm', " + BOX + " }")).isNotEmpty();
        assertThat(problems(6, "{ 'name': 'a', 'model': 'm', 'seen': false }")).singleElement().asString()
                .contains("\"seen\" is for a \"shape\"");
        assertThat(problems(6, "{ 'name': 'a', 'shape': { 'kind': 'ball' } }")).singleElement().asString()
                .contains("object \"a\"", "\"kind\" must be one of");
        assertThat(problems(1, "{ 'name': 'a', 'spawn': 'player' }")).as("older ones stay as they are").isEmpty();
    }

    private static List<String> problems(int version, String object) {
        List<String> out = new ArrayList<>();
        MapFile.read("map.test", map(version, object), Set.of(), out);
        return out;
    }
}
