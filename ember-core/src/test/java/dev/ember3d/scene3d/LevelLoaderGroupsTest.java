package dev.ember3d.scene3d;

import static org.assertj.core.api.Assertions.assertThat;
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
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.render.Model;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Groups in maps (F3-104): the same entities as without, and attached ones as children. */
class LevelLoaderGroupsTest {

    private static final String MANIFEST = """
            { "version": 1, "assets": [
              { "id": "map.raft", "path": "maps/twin.map.json", "type": "json", "group": "level" },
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

    private Level load(String objects) {
        return loader.loadData(world, "map.camp", new JsonReader().parse(("{ 'version': 3, 'objects': [" + objects
                + "] }").replace('\'', '"')));
    }

    @Test
    void groupsMakeTheSameEntitiesAtTheSamePlaces() {
        Level flat = load("{ 'name': 'camp', 'position': [10, 0, 4], 'rotation': [30, 0, 0] },"
                + "{ 'name': 'box', 'model': 'model.crate', 'collider': 'box', 'position': [11.7321, 0.5, 3],"
                + " 'rotation': [75, 0, 0], 'scale': [2, 1, 1] },"
                + "{ 'name': 'crate', 'prefab': 'prefab.box', 'position': [12.4641, 0, 6.5], 'rotation': [30, 0, 0] }");
        Level grouped = load("{ 'name': 'camp', 'position': [10, 0, 4], 'rotation': [30, 0, 0] },"
                + "{ 'name': 'box', 'parent': 'camp', 'model': 'model.crate', 'collider': 'box',"
                + " 'position': [2, 0.5, 0], 'rotation': [45, 0, 0], 'scale': [2, 1, 1] },"
                + "{ 'name': 'crate', 'parent': 'camp', 'prefab': 'prefab.box', 'position': [0.8840, 0, 3.3971] }");
        assertThat(grouped.entities().size).isEqualTo(3);
        for (String name : new String[] {"camp", "box", "crate"}) {
            Transform a = world.get(flat.find(name), Transform.class);
            Transform b = world.get(grouped.find(name), Transform.class);
            assertThat(b.position.dst(a.position)).as(name).isLessThan(0.001f);
            assertThat(Math.abs(b.rotation.dot(a.rotation))).as(name).isCloseTo(1f, within(1e-5f));
            assertThat(b.scale.epsilonEquals(a.scale, 1e-4f)).as(name).isTrue();
            assertThat(b.getParent()).as("no parent in the world").isEqualTo(World.NONE);
            assertThat(world.has(grouped.find(name), Model.class)).isEqualTo(world.has(flat.find(name), Model.class));
        }
        assertThat(grouped.children(grouped.find("camp"), new IntArray()).toArray())
                .containsExactly(grouped.find("box"), grouped.find("crate"));
        assertThat(grouped.children(grouped.find("box"), new IntArray()).size).isZero();
        assertThat(flat.children(flat.find("camp"), new IntArray()).size).isZero();
        world.destroy(grouped.find("box"));
        assertThat(grouped.children(grouped.find("camp"), new IntArray()).size).as("only live ones").isEqualTo(1);
    }

    private static final String RAFT = "{ 'name': 'flag', 'parent': 'mast', 'attached': true, 'position': [0, 2, 0] },"
            + "{ 'name': 'mast', 'parent': 'raft', 'attached': true, 'position': [0, 1, 0], 'model': 'model.crate' },"
            + "{ 'name': 'raft', 'prefab': 'prefab.box', 'position': [5, 0, 0], 'rotation': [90, 0, 0] },"
            + "{ 'name': 'crate', 'parent': 'raft', 'position': [1, 0, 0] }";

    @Test
    void attachedObjectsRideAlong() {
        Level level = load(RAFT);
        int raft = level.find("raft");
        assertThat(world.transforms().getParent(level.find("mast"))).isEqualTo(raft);
        assertThat(world.transforms().getParent(level.find("flag"))).isEqualTo(level.find("mast"));
        assertThat(world.transforms().getParent(level.find("crate"))).isEqualTo(World.NONE);
        assertThat(position(level.find("flag")).epsilonEquals(5f, 3f, 0f, 1e-3f)).isTrue();
        world.get(raft, Transform.class).position.x = 8f;
        assertThat(position(level.find("flag")).epsilonEquals(8f, 3f, 0f, 1e-3f)).isTrue();
        assertThat(position(level.find("crate")).x).isCloseTo(5f, within(1e-3f));
        assertThat(level.children(raft, new IntArray()).size).as("attached or not").isEqualTo(2);
        level.unload();
        assertThat(world.entityCount()).isZero();
    }

    @Test
    void stagedLoadingMakesWhatIsAttachedInOneStep() {
        JsonReader reader = new JsonReader();
        world.clear();
        JsonValue read = reader.parse(("{ 'version': 3, 'objects': [" + RAFT + "] }").replace('\'', '"'));
        JsonValue asset = assets.get("map.raft", JsonValue.class);   // any map of the test assets
        asset.child = read.child;
        LevelLoading loading = loader.begin(world, "map.raft", new Matrix4().setToTranslation(0f, 0f, 7f));
        IntArray made = new IntArray();
        while (!loading.step(System.nanoTime(), made)) {
            for (int i = 0; i < made.size; i++) {
                if (world.name(made.get(i)).equals("raft")) {
                    assertThat(world.transforms().getChildCount(made.get(i))).isEqualTo(1);
                }
            }
        }
        assertThat(made.size).isEqualTo(4);
        assertThat(position(loading.level().find("flag")).epsilonEquals(5f, 3f, 7f, 1e-3f)).isTrue();
    }

    @Test
    @Tag("timing")
    void parentsAreNotTheSlowPartOfALargeMap() {
        StringBuilder flat = new StringBuilder();
        StringBuilder grouped = new StringBuilder();
        for (int i = 0; i < 5000; i++) {
            String object = "{ 'name': 'o" + i + "', 'prefab': 'prefab.box', 'position': [" + i % 70 + ", 0, " + i / 70
                    + "]";
            flat.append(i == 0 ? "" : ",").append(object).append(" }");
            grouped.append(i == 0 ? "" : ",").append(object)
                    .append(i < 200 ? " }" : ", 'parent': 'o" + i % 200 + "' }");
        }
        double[] best = {Double.MAX_VALUE, Double.MAX_VALUE};
        double read = Double.MAX_VALUE;
        for (int round = 0; round < 12; round++) {
            for (int k = 0; k < 2; k++) {
                String text = ("{ 'version': 3, 'objects': [" + (k == 0 ? flat : grouped) + "] }")
                        .replace('\'', '"');
                long before = System.nanoTime();
                JsonValue json = new JsonReader().parse(text);
                read = Math.min(read, (System.nanoTime() - before) / 1e6);
                long start = System.nanoTime();
                Level level = loader.loadData(world, "map.big", json);
                best[k] = Math.min(best[k], (System.nanoTime() - start) / 1e6);
                assertThat(level.entities().size).isEqualTo(5000);
                level.unload();
            }
        }
        System.out.printf("5000 objects: %.1f ms flat, %.1f ms in 200 groups, and %.1f ms for the text%n", best[0],
                best[1], read);
        assertThat(best[1]).as("linear, with room for a busy computer").isLessThan(best[0] * 2 + 20);
    }
}
