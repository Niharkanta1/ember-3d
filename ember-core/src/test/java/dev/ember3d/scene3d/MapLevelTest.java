package dev.ember3d.scene3d;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.assets.internal.ModelNodes;
import dev.ember3d.collision.Collider;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.render.Model;
import dev.ember3d.render.Outline;
import dev.ember3d.render.PointLight;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Loading maps as levels (F3-057), beside and on top of the glTF test level. */
class MapLevelTest {

    private static final String MANIFEST = """
            { "version": 1, "assets": [
              { "id": "map.test", "path": "maps/test.map.json", "type": "json", "group": "level" },
              { "id": "map.twin", "path": "maps/twin.map.json", "type": "json", "group": "level" },
              { "id": "map.bad", "path": "maps/bad.map.json", "type": "json", "group": "level" },
              { "id": "map.later", "path": "data.json", "type": "json", "group": "later" },
              { "id": "level.test", "path": "levels/level-test.gltf", "type": "model", "group": "level" },
              { "id": "model.crate", "path": "models/crate.gltf", "type": "model", "group": "level" },
              { "id": "prefab.box", "path": "prefabs/box3d.json", "type": "json", "group": "level" }
            ] }
            """;

    private GdxAssets assets;
    private LevelLoader loader;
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
        ComponentRegistry registry = new ComponentRegistry()
                .register(LevelNode.class, LevelNode::new)
                .register(SpawnPoint.class, SpawnPoint::new);
        loader = new LevelLoader(assets, new PrefabLibrary(registry, assets, new DefaultEventBus(true)));
    }

    @AfterEach
    void tearDown() {
        assets.dispose();
    }

    private Vector3 position(int entity) {
        return world.transforms().getWorldPosition(entity, new Vector3());
    }

    // ---- criterion 1: the same as a glTF level ----

    @Test
    void aMapMakesTheEntitiesAGltfLevelWithTheSameObjectsMakes() {
        Level gltf = loader.load(world, "level.test");
        Level map = loader.load(world, "map.twin");

        assertThat(map.entities().size).isEqualTo(3);
        for (String name : new String[] {"crate-1", "spawn-player", "door-trigger"}) {
            int a = gltf.find(name);
            int b = map.find(name);
            Transform ta = world.get(a, Transform.class);
            Transform tb = world.get(b, Transform.class);
            assertThat(tb.position.epsilonEquals(ta.position, 1e-5f)).as(name).isTrue();
            assertThat(Math.abs(tb.rotation.dot(ta.rotation))).as(name).isCloseTo(1f, within(1e-5f));
            assertThat(tb.scale.epsilonEquals(ta.scale, 1e-5f)).as(name).isTrue();
            assertThat(world.name(b)).isEqualTo(world.name(a));
            assertThat(new JsonReader().parse(world.get(b, LevelNode.class).properties).toString())
                    .isEqualTo(new JsonReader().parse(world.get(a, LevelNode.class).properties).toString());
            assertThat(world.has(b, Model.class)).isEqualTo(world.has(a, Model.class));
            assertThat(world.has(b, SpawnPoint.class)).isEqualTo(world.has(a, SpawnPoint.class));
            assertThat(world.has(b, Collider.class)).isEqualTo(world.has(a, Collider.class));
        }
        assertThat(world.get(map.find("crate-1"), Outline.class).width).isEqualTo(5f);
        assertThat(world.get(map.find("crate-1"), Model.class).asset).isEqualTo("model.crate");
    }

    // ---- criterion 2: a base ----

    @Test
    void theBaseAndTheObjectsAreOneLevel() {
        Level level = loader.load(world, "map.test");

        assertThat(level.asset()).isEqualTo("map.test");
        assertThat(level.entities().size).as("11 of the base, 4 objects").isEqualTo(15);
        assertThat(world.get(level.find("floor"), LevelNode.class).level).isEqualTo("level.test");
        assertThat(world.get(level.find("floor"), Model.class).asset).isEqualTo("level.test");
        assertThat(world.get(level.find("shelf"), LevelNode.class).level).isEqualTo("map.test");
        IntArray players = level.spawnPoints("player", new IntArray());
        assertThat(players.size).as("one of each").isEqualTo(2);
        assertThat(players.get(1)).isEqualTo(level.find("start"));

        level.unload();
        assertThat(world.entityCount()).isZero();
    }

    @Test
    void aPlacementMovesBoth() {
        Matrix4 placement = new Matrix4().translate(100f, 0f, 0f).rotate(Vector3.Y, 90f);
        Level level = loader.load(world, "map.test", placement);

        assertThat(position(level.find("floor")).x).isCloseTo(100f, within(1e-3f));
        Vector3 start = position(level.find("start"));   // [0, 0, 4] turned to +X
        assertThat(start.x).isCloseTo(104f, within(1e-3f));
        assertThat(start.z).isCloseTo(0f, within(1e-3f));
        assertThat(world.get(level.find("shelf"), Transform.class).rotation.getYaw()).isCloseTo(180f, within(0.01f));
    }

    // ---- F3-094: loading in steps ----

    @Test
    void aLevelBegunInStepsIsTheSameLevel() {
        Matrix4 placement = new Matrix4().translate(100f, 0f, 0f).rotate(Vector3.Y, 90f);
        Level whole = loader.load(world, "map.test", placement);
        loader.prepare("map.test");
        LevelLoading loading = loader.begin(world, "map.test", placement);
        placement.idt();   // may change once begun
        IntArray out = new IntArray();
        int steps = 0;
        while (!loading.step(System.nanoTime() - 1L, out)) {   // no time at all: one object a step
            steps++;
            assertThat(loading.level()).isNull();
        }
        Level level = loading.level();

        assertThat(steps).as("spread out").isGreaterThan(5);
        assertThat(out.toArray()).containsExactlyInAnyOrder(level.entities().toArray());
        assertThat(out.size).isEqualTo(whole.entities().size);
        for (int i = 0; i < whole.entities().size; i++) {
            int a = whole.entities().get(i);
            int b = level.find(world.name(a));
            assertThat(b).as(world.name(a) + " at its place in the file's order").isNotEqualTo(World.NONE)
                    .isEqualTo(level.entities().get(i));
            assertThat(position(b).epsilonEquals(position(a), 1e-4f)).as(world.name(a)).isTrue();
            assertThat(world.has(b, Model.class)).isEqualTo(world.has(a, Model.class));
            assertThat(Level.of(world, b)).isSameAs(level);
        }
        assertThatThrownBy(() -> loading.step(0L, out)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void whatHasValuesOfItsOwnComesTogetherWithTheLevel() {
        LevelLoading loading = loader.begin(world, "map.twin", null);
        IntArray out = new IntArray();
        while (!loading.step(System.nanoTime() - 1L, out)) {
            for (int i = 0; i < out.size; i++) {
                assertThat(world.has(out.get(i), Outline.class)).as("set by crate-1's own value").isFalse();
            }
        }
        int crate = loading.level().find("crate-1");
        assertThat(world.get(crate, Outline.class).width).isEqualTo(5f);
        assertThat(out.peek()).isEqualTo(crate);
    }

    @Test
    void aBadMapBegunInStepsLeavesNothing() {
        LevelException whole = catchThrowableOfType(LevelException.class, () -> loader.load(world, "map.bad"));
        loader.prepare("map.bad");
        LevelLoading loading = loader.begin(world, "map.bad", null);
        IntArray out = new IntArray();
        LevelException steps = catchThrowableOfType(LevelException.class, () -> {
            while (!loading.step(System.nanoTime() - 1L, out)) {
                // on to the end
            }
        });
        assertThat(steps.problems()).containsExactlyInAnyOrderElementsOf(whole.problems());
        assertThat(world.entityCount()).isZero();
        assertThatThrownBy(() -> loading.step(0L, out)).isInstanceOf(IllegalStateException.class);
    }

    // ---- criterion 3: models, colliders, markers ----

    @Test
    void aModelObjectDrawsTheWholeModelWithAColliderAroundIt() {
        Level level = loader.load(world, "map.test");

        int shelf = level.find("shelf");
        Model model = world.get(shelf, Model.class);
        assertThat(model.asset).isEqualTo("model.crate");
        assertThat(model.node).isNull();
        assertThat(world.get(shelf, Outline.class).width).isEqualTo(2f);
        Transform t = world.get(shelf, Transform.class);
        assertThat(t.rotation.getYaw()).isCloseTo(90f, within(0.01f));
        assertThat(t.scale.epsilonEquals(new Vector3(1f, 2f, 3f), 1e-4f)).isTrue();
        Collider c = world.get(shelf, Collider.class);   // the crate is 1 m, standing on its origin
        assertThat(c.shape).isEqualTo(Collider.Shape.BOX);
        assertThat(c.halfX).isCloseTo(0.5f, within(1e-4f));   // the entity's scale is applied by the collision code
        assertThat(c.halfZ).isCloseTo(0.5f, within(1e-4f));
        assertThat(c.minY).isCloseTo(0f, within(1e-4f));
        assertThat(c.maxY).isCloseTo(2f, within(1e-4f));
    }

    @Test
    void theColliderOfAModelWithSeveralNodesIsAroundThemAll() {
        Level level = loader.load(world, "map.test");

        Collider c = world.get(level.find("small-level"), Collider.class);
        assertThat(c.shape).isEqualTo(Collider.Shape.CIRCLE);
        assertThat(c.halfX).isCloseTo(5f, within(1e-3f));       // the floor, 10 m
        assertThat(c.offsetZ + c.halfZ).isCloseTo(5.25f, within(1e-3f));   // the wall behind it
        assertThat(c.offsetZ - c.halfZ).isCloseTo(-5f, within(1e-3f));
        assertThat(c.radius).isEqualTo(c.halfZ);
    }

    @Test
    void aMarkerTakesComponents() {
        Level level = loader.load(world, "map.test");

        int lamp = level.find("lamp-2");
        assertThat(world.get(lamp, PointLight.class).range).isEqualTo(6f);
        assertThat(world.has(lamp, Model.class)).isFalse();
        assertThat(world.get(lamp, LevelNode.class).properties).contains("\"trigger\"");
    }

    // ---- criterion 4: mistakes ----

    @Test
    void aStrictLoaderThrowsAllProblemsAndLeavesNothing() {
        LevelException e = catchThrowableOfType(LevelException.class, () -> loader.load(world, "map.bad"));

        assertThat(e).hasMessageStartingWith("Map 'map.bad' has problems");
        assertThat(e.problems()).containsExactly(
                "map.bad, object \"typo\": unknown key \"postion\" (known: name, position, rotation, scale, prefab, "
                        + "spawn, model, shape, seen, collider, set, properties, parent, attached)",
                "map.bad, object \"floor\": the base has a node with this name",
                "map.bad, object \"no-model\": model 'model.crat' is not in the asset manifest",
                "map.bad, object \"json-model\": model " + modelProblem(),
                e.problems().get(4), e.problems().get(5), e.problems().get(6));
        assertThat(e.problems().get(4)).startsWith("map.bad, object \"no-prefab\": ").contains("prefab.bax");
        assertThat(e.problems().get(5)).startsWith("map.bad, object \"bad-field\": ").contains("widht");
        assertThat(e.problems().get(6)).startsWith("map.bad, object \"bad-collider\": collider must be");
        assertThat(world.entityCount()).isZero();
    }

    private String modelProblem() {
        return catchThrowableOfType(IllegalArgumentException.class,
                () -> ModelNodes.read(assets, "prefab.box")).getMessage();
    }

    @Test
    void aLenientLoaderLoadsTheRest() {
        Level level = loader.setStrict(false).load(world, "map.bad");

        assertThat(level.problems()).hasSize(7);
        assertThat(level.find("typo")).isNotEqualTo(World.NONE);
        assertThat(level.find("good")).isNotEqualTo(World.NONE);
        assertThat(level.find("no-prefab")).isEqualTo(World.NONE);
        assertThat(world.has(level.find("bad-field"), Outline.class)).isFalse();
        assertThat(world.has(level.find("bad-collider"), Collider.class)).isFalse();
        assertThat(world.get(level.find("floor"), LevelNode.class).level).as("the base's").isEqualTo("level.test");
    }

    @Test
    void whatIsNotALoadedMapIsRefused() {
        assertThatThrownBy(() -> loader.load(world, "map.none")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("map.none");
        assertThatThrownBy(() -> loader.load(world, "map.later")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("'map.later' is not loaded");
        assertThatThrownBy(() -> loader.setStrict(false).load(world, "prefab.box"))
                .isInstanceOf(LevelException.class).hasMessageContaining("\"objects\" is required");
        assertThat(world.entityCount()).isZero();
    }

    // ---- loadData (F3-058) ----

    @Test
    void dataThatIsNoAssetLoadsTheSameAndIsNotChanged() {
        JsonValue data = assets.get("map.test", JsonValue.class);
        String before = data.toString();

        Level level = loader.loadData(world, "map.new", data);

        assertThat(level.asset()).isEqualTo("map.new");
        assertThat(level.entities().size).isEqualTo(15);
        assertThat(world.get(level.find("shelf"), LevelNode.class).level).isEqualTo("map.new");
        assertThat(data.toString()).isEqualTo(before);
        level.unload();
        LevelException e = catchThrowableOfType(LevelException.class,
                () -> loader.loadData(world, "map.new", assets.get("map.bad", JsonValue.class)));
        assertThat(e.problems()).hasSize(7).allMatch(p -> p.startsWith("map.new, object "));
        assertThat(world.entityCount()).isZero();
    }
}
