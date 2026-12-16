package dev.ember3d.scene3d;

import dev.ember3d.collision.Collision;
import dev.ember3d.collision.Collider;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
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
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.Model;
import dev.ember3d.render.Outline;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.SpotLight;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Level loading from glTF nodes (F3-021) with {@code levels/level-test.gltf} (made by demo-empty's make_room.py). */
class LevelLoaderTest {

    private static final FileHandleResolver RESOLVER =
            path -> Gdx.files.internal(path.startsWith("assets-test/") ? path : "assets-test/" + path);
    private static final String MANIFEST = """
            { "version": 1, "assets": [
              { "id": "level.test", "path": "levels/level-test.gltf", "type": "model", "group": "level" },
              { "id": "level.bad", "path": "levels/level-bad.gltf", "type": "model", "group": "level" },
              { "id": "model.crate", "path": "models/crate.gltf", "type": "model", "group": "level" },
              { "id": "prefab.box", "path": "prefabs/box3d.json", "type": "json", "group": "level" },
              { "id": "model.later", "path": "models/column.gltf", "type": "model", "group": "later" }
            ] }
            """;

    private GdxAssets assets;
    private PrefabLibrary prefabs;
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
        assets = new GdxAssets(AssetManifest.parse(MANIFEST, "test manifest"), RESOLVER);
        assets.loadGroup("level").finish();
        ComponentRegistry registry = new ComponentRegistry()
                .register(LevelNode.class, LevelNode::new)
                .register(SpawnPoint.class, SpawnPoint::new);
        prefabs = new PrefabLibrary(registry, assets, new DefaultEventBus(true));
        loader = new LevelLoader(assets, prefabs);
    }

    @AfterEach
    void tearDown() {
        assets.dispose();
    }

    private Vector3 position(int entity) {
        return world.transforms().getWorldPosition(entity, new Vector3());
    }

    // ---- criterion 1: mesh nodes ----

    @Test
    void meshNodesBecomeEntitiesDrawingTheirNodeAtTheNodePose() {
        Level level = loader.load(world, "level.test");

        int floor = level.find("floor");
        assertThat(floor).isNotEqualTo(World.NONE);
        Model model = world.get(floor, Model.class);
        assertThat(model.asset).isEqualTo("level.test");
        assertThat(model.node).isEqualTo("floor");
        assertThat(position(floor).y).isCloseTo(-0.1f, within(1e-5f));
        assertThat(world.get(floor, Transform.class).scale).isEqualTo(new Vector3(10f, 0.1f, 10f));
    }

    @Test
    void nestedNodesGetTheirParentsPose() {
        Level level = loader.load(world, "level.test");

        int pillar = level.find("pillar");
        Vector3 p = position(pillar);
        assertThat(p.x).isCloseTo(2f, within(1e-4f));
        assertThat(p.z).isCloseTo(-1f, within(1e-4f));
        assertThat(world.get(pillar, Transform.class).rotation.getYaw()).isCloseTo(90f, within(0.01f));
        Vector3 scale = world.get(pillar, Transform.class).scale;   // turned and unevenly scaled: axes kept
        assertThat(scale.x).isCloseTo(1f, within(1e-4f));
        assertThat(scale.y).isCloseTo(3f, within(1e-4f));
        assertThat(scale.z).isCloseTo(2f, within(1e-4f));
    }

    @Test
    void emptyNodesWithoutPropertiesCreateNothing() {
        Level level = loader.load(world, "level.test");

        assertThat(level.find("group")).isEqualTo(World.NONE);
        assertThat(level.find("empty")).isEqualTo(World.NONE);
        // floor, wall, pillar, crate-1, two spawns, three lights, blocker, door-trigger
        assertThat(level.entities().size).isEqualTo(11);
        assertThat(world.entityCount()).isEqualTo(11);
    }

    // ---- criterion 2: placement ----

    @Test
    void placementMovesAndTurnsEveryEntity() {
        Matrix4 placement = new Matrix4().translate(100f, 0f, 0f).rotate(Vector3.Y, 90f);
        Level level = loader.load(world, "level.test", placement);

        Vector3 floor = position(level.find("floor"));
        assertThat(floor.x).isCloseTo(100f, within(1e-3f));
        assertThat(floor.y).isCloseTo(-0.1f, within(1e-3f));
        Vector3 pillar = position(level.find("pillar"));
        assertThat(pillar.x).isCloseTo(99f, within(1e-3f));
        assertThat(pillar.z).isCloseTo(-2f, within(1e-3f));
        assertThat(world.get(level.find("pillar"), Transform.class).rotation.getYaw()).isCloseTo(180f,
                within(0.01f));
    }

    // ---- criterion 3: prefabs ----

    @Test
    void prefabNodesSpawnThePrefabWithOverridesAndTheNodePose() {
        Level level = loader.load(world, "level.test");

        int crate = level.find("crate-1");
        Model model = world.get(crate, Model.class);
        assertThat(model.asset).isEqualTo("model.crate");   // the prefab's model, not the placeholder node
        assertThat(model.node).isNull();
        assertThat(world.get(crate, Outline.class).width).isEqualTo(5f);   // override from the node
        Transform t = world.get(crate, Transform.class);
        assertThat(t.position).isEqualTo(new Vector3(3f, 0f, 3f));
        assertThat(t.scale.x).isCloseTo(1f, within(1e-4f));   // prefab 2 x node 0.5
        assertThat(t.rotation.getYaw()).isCloseTo(90f, within(0.01f));
        assertThat(world.get(crate, LevelNode.class).node).isEqualTo("crate-1");
    }

    // ---- criterion 4: spawn points and hidden meshes ----

    @Test
    void spawnNodesAreFoundByTag() {
        Level level = loader.load(world, "level.test");

        IntArray players = level.spawnPoints("player", new IntArray());
        assertThat(players.size).isEqualTo(1);
        int player = players.first();
        assertThat(position(player)).isEqualTo(new Vector3(-3f, 0f, -3f));
        assertThat(world.get(player, Transform.class).rotation.getYaw()).isCloseTo(180f, within(0.01f));
        assertThat(world.has(player, Model.class)).isFalse();
        assertThat(level.spawnPoints("enemy", new IntArray()).size).isEqualTo(1);
        assertThat(level.spawnPoints("boss", new IntArray()).size).isZero();
    }

    @Test
    void hiddenMeshesAreNotDrawnButKeepTheirProperties() {
        Level level = loader.load(world, "level.test");

        int blocker = level.find("blocker");
        assertThat(blocker).isNotEqualTo(World.NONE);
        assertThat(world.has(blocker, Model.class)).isFalse();
        assertThat(world.get(blocker, LevelNode.class).properties).contains("collider");
    }

    // ---- criteria 5 and 6: fields and other properties ----

    @Test
    void componentFieldsOnMeshNodesAddComponentsAndOtherPropertiesAreKept() {
        Level level = loader.load(world, "level.test");

        int wall = level.find("wall");
        assertThat(world.get(wall, Outline.class).width).isEqualTo(3f);
        JsonValue properties = new JsonReader().parse(world.get(wall, LevelNode.class).properties);
        assertThat(properties.getString("collider")).isEqualTo("box");
        assertThat(properties.getString("note")).isEqualTo("north");
        assertThat(world.get(level.find("door-trigger"), LevelNode.class).properties).contains("\"trigger\"");
        assertThat(world.get(level.find("floor"), LevelNode.class).properties).isEqualTo("{}");
        assertThat(world.get(level.find("floor"), LevelNode.class).level).isEqualTo("level.test");
    }

    @Test
    void strictLoadingThrowsEveryProblemWithItsNodeAndLeavesNothing() {
        LevelException e = catchThrowableOfType(LevelException.class, () -> loader.load(world, "level.bad"));

        assertThat(e.problems()).hasSize(4);
        assertThat(e.problems().get(0)).startsWith("level.bad, node \"typo-prefab\": ").contains("prefab.crat");
        assertThat(e.problems().get(1)).startsWith("level.bad, node \"typo-component\": ").contains("Outlin");
        assertThat(e.problems().get(2)).startsWith("level.bad, node \"typo-field\": ").contains("widht");
        assertThat(e.problems().get(3)).startsWith("level.bad, node \"wrong-type\": ").contains("wide");
        assertThat(world.entityCount()).isZero();
    }

    @Test
    void lenientLoadingSkipsBadPropertiesAndLoadsTheRest() {
        Level level = loader.setStrict(false).load(world, "level.bad");

        assertThat(level.problems()).hasSize(4);
        assertThat(level.find("good")).isNotEqualTo(World.NONE);
        assertThat(level.find("typo-prefab")).isEqualTo(World.NONE);
        int typo = level.find("typo-component");
        assertThat(world.has(typo, Model.class)).isTrue();
        assertThat(world.has(typo, Outline.class)).isFalse();
    }

    // ---- criterion 7: lights ----

    @Test
    void punctualLightsBecomeLightComponents() {
        Level level = loader.load(world, "level.test");

        int lamp = level.find("lamp");
        PointLight point = world.get(lamp, PointLight.class);
        assertThat(point.color.g).isCloseTo(0.5f, within(1e-5f));
        assertThat(point.intensity).isEqualTo(12f);
        assertThat(point.range).isEqualTo(8f);
        assertThat(position(lamp).y).isCloseTo(3f, within(1e-5f));

        int sun = level.find("sun");
        assertThat(world.get(sun, DirectionalLight.class).intensity).isEqualTo(2.5f);
        Vector3 forward = world.get(sun, Transform.class).getForward(new Vector3());
        assertThat(forward.y).isCloseTo(-1f, within(1e-4f));   // glTF lights shine along -Z: here straight down

        SpotLight spot = world.get(level.find("torch"), SpotLight.class);
        assertThat(spot.innerAngle).isCloseTo(10f, within(1e-3f));
        assertThat(spot.outerAngle).isCloseTo(30f, within(1e-3f));
        assertThat(spot.intensity).isEqualTo(30f);
        assertThat(spot.range).isEqualTo(new SpotLight().range);   // no range in the file: the default
    }

    // ---- criterion 8: find, names, unload ----

    @Test
    void colliderNodesGetCollidersFromTheirMeshBounds() {
        Level level = loader.load(world, "level.test");
        int wall = level.find("wall");          // unit box mesh (x, z -0.5 .. 0.5, y 0 .. 1), scale (10, 2, 0.5)
        int blocker = level.find("blocker");    // hidden, still collides

        Collider c = world.get(wall, Collider.class);
        assertThat(c.shape).isEqualTo(Collider.Shape.BOX);
        assertThat(c.halfX).isCloseTo(0.5f, within(1e-5f));
        assertThat(c.halfZ).isCloseTo(0.5f, within(1e-5f));
        assertThat(c.minY).isCloseTo(0f, within(1e-5f));
        assertThat(c.maxY).isCloseTo(2f, within(1e-5f));
        assertThat(world.get(blocker, Collider.class)).isNotNull();
        assertThat(world.get(level.find("floor"), Collider.class)).isNull();

        Collision collision = new Collision(world, new DefaultEventBus(false));
        collision.step();
        IntArray out = new IntArray();
        assertThat(collision.overlapPoint(4.9f, 5.2f, 1f, ~0, out)).isEqualTo(1);   // the wall spans x -5 .. 5
        assertThat(out.first()).isEqualTo(wall);
        assertThat(collision.overlapPoint(4.9f, 5.3f, 1f, ~0, out)).isZero();       // and z 4.75 .. 5.25
        assertThat(collision.overlapPoint(0f, 5f, 2.5f, ~0, out)).isZero();         // and y 0 .. 2
    }

    @Test
    void entitiesAreNamedAfterTheirNodesAndUnloadDestroysThem() {
        Level level = loader.load(world, "level.test");

        assertThat(world.findByName("wall")).isEqualTo(level.find("wall"));
        assertThat(world.name(level.find("lamp"))).isEqualTo("lamp");
        world.destroy(level.find("floor"));
        assertThat(level.find("floor")).isEqualTo(World.NONE);

        level.unload();

        assertThat(world.entityCount()).isZero();
        assertThat(level.entities().size).isZero();
        assertThat(level.find("wall")).isEqualTo(World.NONE);
    }

    @Test
    void aMissingOrUnloadedAssetIsRefusedWithItsId() {
        assertThatThrownBy(() -> loader.load(world, "level.nope")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("level.nope");
        assertThatThrownBy(() -> loader.load(world, "model.later")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("model.later").hasMessageContaining("not loaded");
    }

    @Test
    void theSameLevelLoadsTwiceSideBySide() {
        Level a = loader.load(world, "level.test");
        Level b = loader.load(world, "level.test", new Matrix4().translate(0f, 0f, 50f));

        assertThat(a.find("wall")).isNotEqualTo(b.find("wall"));
        assertThat(world.findByName("wall")).isEqualTo(b.find("wall"));   // World's rule: the last name wins
        a.unload();
        assertThat(world.entityCount()).isEqualTo(11);
    }

    @Test
    void anEntityKnowsTheLevelItIsFrom() {
        Level a = loader.load(world, "level.test");
        Level b = loader.load(world, "level.test");
        int wall = a.find("wall");
        int own = world.create();

        assertThat(Level.of(world, wall)).isSameAs(a);
        assertThat(Level.of(world, b.find("wall"))).isSameAs(b);
        assertThat(Level.of(world, own)).isNull();
        assertThat(Level.of(world, World.NONE)).isNull();
        world.add(own, new LevelNode("level.test", "wall", "{}"));
        assertThat(Level.of(world, own)).as("a marker made by a game").isNull();

        a.unload();
        assertThat(Level.of(world, wall)).isNull();
        for (int i = 0; i < 20; i++) {   // the numbers of the destroyed entities are used again
            assertThat(Level.of(world, world.create())).isNull();
        }
        assertThat(Level.of(world, b.find("wall"))).isSameAs(b);
    }

    @Test
    void aTurnedUnevenlyScaledPoseKeepsItsRotationAndScale() {
        // Blender's Add > Cube scaled (1.5, 0.25, 0.5) and turned 30 degrees, as glTF writes it (F3-037).
        Quaternion turn = new Quaternion(Vector3.Y, 30f);
        Matrix4 pose = new Matrix4(new Vector3(-3, 0.25f, 3), turn, new Vector3(1.5f, 0.25f, 0.5f));

        Vector3 scale = LevelLoader.scaleOf(pose, new Vector3());
        Quaternion rotation = LevelLoader.rotationOf(pose, scale, new Quaternion());

        assertThat(scale.epsilonEquals(1.5f, 0.25f, 0.5f, 1e-5f)).isTrue();
        assertThat(rotation.getYaw()).isCloseTo(30f, within(1e-3f));
        assertThat(rotation.getPitch()).isCloseTo(0f, within(1e-3f));
        assertThat(rotation.getRoll()).isCloseTo(0f, within(1e-3f));
        Matrix4 rebuilt = new Matrix4(new Vector3(-3, 0.25f, 3), rotation, scale);
        for (int k = 0; k < 16; k++) {
            assertThat(rebuilt.val[k]).as("element %d", k).isCloseTo(pose.val[k], within(1e-4f));
        }
    }
}
