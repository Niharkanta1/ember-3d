package dev.ember3d.scene3d;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.assets.ModelGeometry;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.collision.Collider;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSchema;
import dev.ember3d.data.LevelWord;
import dev.ember3d.data.MeshRef;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Words of other modules on level nodes and map objects (F3-062), with a word made up here. */
class LevelWordTest {

    /** What the word {@code coat} makes. */
    public static final class Coat {
        public String kind;
        public float size = 1f;
        MeshRef mesh;
    }

    private static class CoatWord implements LevelWord {
        @Override
        public String key() {
            return "coat";
        }

        @Override
        public List<String> values() {
            return List.of("thin", "thick", "fur");
        }

        @Override
        public String apply(World world, int entity, MeshRef mesh, String value) {
            if (value.equals("fur") && mesh.model() == null) {
                return "coat \"fur\" needs a mesh";
            }
            Coat coat = new Coat();
            coat.kind = value;
            coat.size = 2f;
            coat.mesh = mesh;
            world.add(entity, coat);
            return null;
        }
    }

    private static final String MANIFEST = """
            { "version": 1, "assets": [
              { "id": "level.test", "path": "levels/level-test.gltf", "type": "model", "group": "level" },
              { "id": "level.words", "path": "levels/level-words.gltf", "type": "model", "group": "level" },
              { "id": "model.crate", "path": "models/crate.gltf", "type": "model", "group": "level" },
              { "id": "prefab.box", "path": "prefabs/box3d.json", "type": "json", "group": "level" }
            ] }
            """;

    private GdxAssets assets;
    private final World world = new World(true);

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
        assets = new GdxAssets(AssetManifest.parse(MANIFEST, "test manifest"),
                path -> Gdx.files.internal(path.startsWith("assets-test/") ? path : "assets-test/" + path));
        assets.loadGroup("level").finish();
    }

    @AfterEach
    void tearDown() {
        assets.dispose();
    }

    private static ComponentRegistry registry() {
        return new ComponentRegistry().register(LevelNode.class, LevelNode::new)
                .register(SpawnPoint.class, SpawnPoint::new).register(Coat.class, Coat::new);
    }

    private LevelLoader loader(ComponentRegistry registry) {
        return new LevelLoader(assets, new PrefabLibrary(registry, assets, new DefaultEventBus(true)));
    }

    private LevelLoader loader() {
        return loader(registry().registerLevelWord(new CoatWord()));
    }

    private static JsonValue map(String objects) {
        return new JsonReader().parse("{ \"version\": 1, \"objects\": [" + objects.replace('\'', '"') + "] }");
    }

    // ---- in a map ----

    @Test
    void aWordMakesItsComponentAndFieldsWin() {
        Level level = loader().loadData(world, "map.x", map("""
                { 'name': 'a', 'model': 'model.crate', 'coat': 'thick', 'set': { 'Coat.size': 5 } },
                { 'name': 'b', 'coat': 'thin', 'collider': 'box' }"""));

        Coat a = world.get(level.find("a"), Coat.class);
        assertThat(a.kind).isEqualTo("thick");
        assertThat(a.size).isEqualTo(5f);
        assertThat(a.mesh.model()).isEqualTo("model.crate");
        assertThat(a.mesh.node()).isNull();
        assertThat(a.mesh.bounds().isValid()).isTrue();
        Coat b = world.get(level.find("b"), Coat.class);
        assertThat(b.size).isEqualTo(2f);
        assertThat(b.mesh).isEqualTo(MeshRef.NONE);
        assertThat(world.has(level.find("b"), Collider.class)).isTrue();
        assertThat(world.get(level.find("b"), LevelNode.class).properties).contains("\"coat\":\"thin\"");
    }

    @Test
    void problemsNameTheObject() {
        LevelException e = catchThrowableOfType(LevelException.class, () -> loader().loadData(world, "map.x", map("""
                { 'name': 'a', 'coat': 'wool' },
                { 'name': 'b', 'coat': 'fur' },
                { 'name': 'c', 'prefab': 'prefab.box', 'coat': 'thin' },
                { 'name': 'd', 'coat': 3 },
                { 'name': 'e', 'properties': { 'coat': 'thin' } },
                { 'name': 'f', 'cote': 'thin' }""")));

        assertThat(e.problems()).containsExactlyInAnyOrder(
                "map.x, object \"a\": coat must be \"thin\", \"thick\" or \"fur\" (was \"wool\")",
                "map.x, object \"b\": coat \"fur\" needs a mesh",
                "map.x, object \"c\": \"coat\" is not used with \"prefab\"; set its component's fields instead",
                "map.x, object \"d\": \"coat\" must be text",
                "map.x, object \"e\": \"coat\" in \"properties\" belongs to the object itself",
                "map.x, object \"f\": unknown key \"cote\" (known: name, position, rotation, scale, prefab, spawn, "
                        + "model, shape, seen, collider, set, properties, parent, attached, coat)");
        assertThat(world.entityCount()).isZero();
    }

    @Test
    void withoutTheWordTheKeyIsUnknownInAMap() {
        LevelException e = catchThrowableOfType(LevelException.class, () -> loader(registry()).loadData(world, "map.x",
                map("{ 'name': 'a', 'coat': 'thin' }")));

        assertThat(e.problems()).hasSize(1).first().asString().contains("unknown key \"coat\"");
    }

    @Test
    void aRoomMapMayUseAWord() {
        RoomModule room = new RoomModules(assets, 8f).read("map.x", map("""
                { 'name': 'room', 'properties': { 'room': 'normal', 'width': 1, 'depth': 1 } },
                { 'name': 'door', 'position': [0, 0, 4], 'properties': { 'socket': 'door' } },
                { 'name': 'a', 'model': 'model.crate', 'coat': 'thick' }"""));

        assertThat(room.asset()).isEqualTo("map.x");
    }

    // ---- in glTF ----

    @Test
    void nodesGetTheirOwnMeshAndHiddenOnesToo() {
        Level level = loader().load(world, "level.words");

        Coat wall = world.get(level.find("wall"), Coat.class);
        assertThat(wall.mesh.model()).isEqualTo("level.words");
        assertThat(wall.mesh.node()).isEqualTo("wall");
        assertThat(wall.size).isEqualTo(7f);
        Coat hidden = world.get(level.find("hidden"), Coat.class);
        assertThat(hidden.mesh.node()).isEqualTo("hidden");
        assertThat(world.has(level.find("hidden"), dev.ember3d.render.Model.class)).isFalse();
        assertThat(world.get(level.find("marker"), Coat.class).mesh).isEqualTo(MeshRef.NONE);
        assertThat(world.has(level.find("box"), Coat.class)).as("not used on a prefab node").isFalse();
    }

    @Test
    void withoutTheWordTheNodesLoadAsBefore() {
        ComponentRegistry registry = registry();

        Level level = loader(registry).load(world, "level.words");

        assertThat(level.problems()).isEmpty();
        assertThat(world.get(level.find("marker"), LevelNode.class).properties).contains("coat");
    }

    // ---- the registry ----

    @Test
    void takenAndWrongKeysAreRefused() {
        ComponentRegistry registry = registry().registerLevelWord(new CoatWord());

        assertThat(registry.levelWords()).containsExactly("coat");
        assertThatThrownBy(() -> registry.registerLevelWord(new CoatWord())).hasMessageContaining("already registered");
        for (String key : new String[] {"collider", "prefab", "a.b", " "}) {
            assertThatThrownBy(() -> registry.registerLevelWord(new CoatWord() {
                @Override
                public String key() {
                    return key;
                }
            })).isInstanceOf(IllegalArgumentException.class).hasMessageContaining(key);
        }
    }

    @Test
    void aComponentHasOneDrawing() {
        ComponentRegistry registry = registry();
        assertThat(registry.drawing(Coat.class)).isNull();

        registry.registerDrawing(Coat.class, (w, e, coat, a, debug) -> "nothing to draw");

        assertThat(registry.drawnComponents()).contains(Coat.class);
        assertThat(registry.drawing(Coat.class).draw(world, 0, new Coat(), assets, null)).isEqualTo("nothing to draw");
        assertThatThrownBy(() -> registry.registerDrawing(Coat.class, (w, e, coat, a, debug) -> null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theSchemaListsTheWords() {
        String with = ComponentSchema.json(registry().registerLevelWord(new CoatWord()));

        assertThat(with).endsWith("""
                  },
                  "levelWords": {
                    "coat": ["thin", "thick", "fur"]
                  }
                }
                """);
        assertThat(new JsonReader().parse(with).get("levelWords").get("coat").asStringArray()).hasSize(3);
        assertThat(ComponentSchema.json(registry())).doesNotContain("levelWords");
    }

    // ---- the geometry of nodes ----

    @Test
    void oneNodeIsReadInItsOwnSpaceWithoutItsChildren() {
        ModelGeometry pillar = ModelGeometry.read(assets, "level.test", "pillar");

        BoundingBox box = box(pillar);
        assertThat(pillar.indices.length).isEqualTo(36);
        assertThat(box.getCenterX()).as("the node's place in the file is not applied").isCloseTo(0f, within(1e-4f));
        assertThatThrownBy(() -> ModelGeometry.read(assets, "level.test", "group"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no node \"group\" with a mesh").hasMessageContaining("pillar");
    }

    @Test
    void theNodesTogetherAreTheWholeModel() {
        List<ModelGeometry> nodes = ModelGeometry.readNodes(assets, "level.test");
        ModelGeometry whole = ModelGeometry.read(assets, "level.test");

        BoundingBox all = new BoundingBox().inf();
        int indices = 0;
        for (ModelGeometry node : nodes) {
            all.ext(box(node));
            indices += node.indices.length;
        }
        assertThat(nodes.size()).isGreaterThan(2);
        assertThat(indices).isEqualTo(whole.indices.length);
        assertThat(all.min.dst(box(whole).min) + all.max.dst(box(whole).max)).isLessThan(1e-3f);
    }

    private static BoundingBox box(ModelGeometry g) {
        BoundingBox box = new BoundingBox().inf();
        for (int i = 0; i < g.vertices.length; i += 3) {
            box.ext(g.vertices[i], g.vertices[i + 1], g.vertices[i + 2]);
        }
        return box;
    }
}
