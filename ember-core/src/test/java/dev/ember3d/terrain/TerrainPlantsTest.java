package dev.ember3d.terrain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.assets.MeshData;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.collision.Collider;
import dev.ember3d.core.Phase;
import dev.ember3d.core.Time;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.GraphicsSettings;
import dev.ember3d.render.InstanceRecord;
import dev.ember3d.render.Materials;
import dev.ember3d.render.Model;
import dev.ember3d.render.ModelInstances;
import dev.ember3d.render.Renderer;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Trees as entities that can be asked for and cut down, and grass that grows from numbers (F3-116). */
class TerrainPlantsTest {

    private static final String KINDS = """
            { "version": 1, "data": "x", "layers": [ { "name": "grass", "color": "#808080" } ],
              "waters": [ { "height": -3, "from": [-30, 0] } ],
              "grass": [ { "name": "meadow", "density": 4 }, { "name": "reed", "density": 2, "wet": true } ],
              "trees": [ { "name": "oak", "model": "model.oak", "far": "model.sign", "farFrom": 40, "trunk": 0.5 },
                         { "name": "bush", "model": "model.bush", "trunk": 0 } ] }
            """;

    private GdxAssets assets;
    private final World world = new World(true);
    private final GraphicsSettings high = GraphicsSettings.of(GraphicsLevel.HIGH);
    private final PerspectiveCamera camera = new PerspectiveCamera();
    private final Renderer renderer = (Renderer) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[] {Renderer.class}, (proxy, method, args) -> method.getName().equals("graphics") ? high
                    : method.getName().equals("materials") ? NO_MATERIALS
                    : method.getName().equals("camera") ? camera : null);
    private static final Materials NO_MATERIALS = (Materials) Proxy.newProxyInstance(
            TerrainPlantsTest.class.getClassLoader(), new Class<?>[] {Materials.class}, (proxy, method, args) -> null);

    @BeforeEach
    void open() {
        HeadlessGdx.install();
        assets = new GdxAssets(AssetManifest.parse("{ \"version\": 1, \"assets\": [] }", "test"),
                path -> Gdx.files.internal(path));
        for (String id : List.of("model.oak", "model.bush", "model.sign")) {
            assets.createModel(id, TerrainPlants.tuft(1f));
        }
    }

    @AfterEach
    void close() {
        assets.dispose();
        HeadlessGdx.clear();
    }

    private Terrain land(TerrainPlantData plants) {
        List<String> problems = new ArrayList<>();
        Terrain out = Terrain.read(assets, "terrain.x", new JsonReader().parse(KINDS), LakeFillTest.hollows(), plants,
                new Vector3(10f, 5f, 0f), problems);
        assertThat(problems).isEmpty();
        return out;
    }

    private static TerrainPlantData meadow() {
        TerrainPlantData out = new TerrainPlantData(128, 128);
        Arrays.fill(out.makeGrass("meadow"), (byte) 255);
        return out;
    }

    @Test
    void theFileKeepsEverything() {
        TerrainPlantData plants = meadow();
        plants.grass("meadow")[77] = 5;
        plants.addTree("oak", -3.25f, 60.5f, 90f, 1.25f);
        plants.addTree("bush", 1f, 2f, 0f, 0.5f);
        byte[] file = plants.write();
        TerrainPlantData back = TerrainPlantData.read(file);
        assertThat(back.grass("meadow")).isEqualTo(plants.grass("meadow"));
        assertThat(back.trees()).isEqualTo(2);
        assertThat(back.treeKind(0)).isEqualTo("oak");
        assertThat(back.treeX(0)).isEqualTo(-3.25f);
        assertThat(back.treeTurn(0)).isEqualTo(90f);
        assertThat(back.treeSize(0)).isEqualTo(1.25f);
        assertThat(back.write()).isEqualTo(file);
        file[file.length - 9] ^= 3;
        assertThatThrownBy(() -> TerrainPlantData.read(file)).hasMessageContaining("damaged");
        assertThatThrownBy(() -> TerrainPlantData.read(new byte[30])).hasMessageContaining("no .plants file");
    }

    @Test
    void treesAreEntitiesWithTrunks() {
        TerrainPlantData plants = new TerrainPlantData(128, 128);
        plants.addTree("oak", 0f, 40f, 0f, 2f);
        plants.addTree("bush", 0f, -40f, 0f, 1f);
        plants.addTree("elm", 1f, 1f, 0f, 1f);      // of no kind that there is
        Terrain t = land(plants);
        t.place(world, null, null);
        t.update(Long.MAX_VALUE);
        assertThat(t.waiting()).isZero();
        IntArray near = new IntArray();
        assertThat(t.plants().treesNear(10f, 0f, 60f, near)).isEqualTo(2);
        assertThat(t.plants().treesNear(10f, 39f, 1.5f, near)).isEqualTo(1);
        int oak = near.peek();
        assertThat(t.plants().treeKind(oak)).isEqualTo("oak");
        assertThat(t.plants().treePosition(oak, new Vector3())).matches(p -> p.epsilonEquals(10f, 10f, 40f, 0.001f));

        int entity = world.family(TerrainPlants.TreeMark.class, Collider.class).entities().first();
        assertThat(world.family(TerrainPlants.TreeMark.class, Collider.class).entities().size).isEqualTo(1);
        assertThat(world.get(entity, Collider.class).radius).isEqualTo(0.5f);
        assertThat(world.get(entity, Collider.class).maxY).isEqualTo(6f);
        assertThat(world.get(entity, Model.class).instanced).isTrue();
        assertThat(t.plants().treeOf(entity)).isEqualTo(oak);

        t.data().setHeight(64, 104, 20f);
        t.changed(64, 104, 64, 104, true);
        t.update(Long.MAX_VALUE);
        entity = world.family(TerrainPlants.TreeMark.class, Collider.class).entities().first();
        assertThat(world.get(entity, Transform.class).position.y).as("follows the ground").isGreaterThan(24.8f);

        t.plants().removeTree(oak);
        assertThat(world.family(TerrainPlants.TreeMark.class, Collider.class).entities().size).isZero();
        assertThat(t.plants().treesNear(10f, 40f, 5f, near)).isZero();
        assertThatThrownBy(() -> t.plants().treePosition(oak, new Vector3())).hasMessageContaining("was removed");
        assertThatThrownBy(() -> t.plants().treeKind(99)).hasMessageContaining("There is no tree 99");
        t.release();
        assertThat(world.family(Transform.class).entities().size).isZero();
    }

    /** The numbers that every device gets; when they change, all painted meadows change. */
    @Test
    void theSameGrassGrowsEverywhere() {
        TerrainPlantData plants = meadow();
        plants.makeGrass("reed");
        Terrain t = land(plants);
        List<TerrainStyle.Grass> kinds = TerrainStyle.read(assets, "x", new JsonReader().parse(KINDS),
                new ArrayList<>()).grass;
        ModelInstances out = new ModelInstances();
        int count = t.plants().place(kinds.get(0), plants.grass("meadow"), 80, 96, 1f, null);
        out.records(count);
        assertThat(t.plants().place(kinds.get(0), plants.grass("meadow"), 80, 96, 1f, out)).isEqualTo(count);
        var records = out.records(count);
        long hash = 7;
        for (int i = 0; i < count * ModelInstances.RECORD_BYTES; i++) {
            hash = hash * 31 + records.get(i);
        }
        assertThat(count).as("four a square metre").isEqualTo(16 * 16 * 4);
        assertThat(hash).isEqualTo(GOLDEN);
        for (int i = 0; i < count; i++) {
            assertThat(InstanceRecord.x(records, i)).isBetween(-8f, 8f);
            assertThat(InstanceRecord.y(records, i)).isEqualTo(-0.03f, within(0.002f));
        }
        int thin = t.plants().place(kinds.get(0), plants.grass("meadow"), 80, 96, 0.5f, null);
        assertThat(thin).as("half of it").isBetween(460, 564);
    }

    private static final long GOLDEN = -5950598147466457257L;

    @Test
    void grassGrowsRoundTheCameraAndNotUnderWater() {
        TerrainPlantData plants = meadow();
        Arrays.fill(plants.makeGrass("reed"), (byte) 255);
        Terrain t = land(plants);
        t.place(world, null, null);
        t.update(Long.MAX_VALUE);
        Vector3 eye = new Vector3(10f - 30f, 6f, 0f);
        t.plants().show(renderer, eye, 0f, Long.MAX_VALUE);
        var family = world.family(ModelInstances.class, Transform.class);
        assertThat(t.plants().tufts()).isPositive();
        int meadow = 0;
        int reed = 0;
        for (int i = 0; i < family.entities().size; i++) {
            ModelInstances its = world.get(family.entities().get(i), ModelInstances.class);
            Vector3 at = world.get(family.entities().get(i), Transform.class).position;
            assertThat(at.dst(eye.x, at.y, eye.z)).isLessThan(high.grassFadeEnd + 24f);
            for (int k = 0; k < its.count(); k++) {
                var records = its.records(its.count());
                if (t.waterOf(at.x + InstanceRecord.x(records, k), at.z + InstanceRecord.z(records, k)) >= 0
                        && Math.abs(InstanceRecord.y(records, k) + at.y - 2f) > 0.1f) {   // not at the shore
                    meadow += its.model.contains("tuft 0") ? 1 : 0;
                    reed += its.model.contains("tuft 0") ? 0 : 1;
                }
            }
        }
        assertThat(meadow).isZero();
        assertThat(reed).isPositive();
        int before = t.plants().tufts();
        t.plants().show(renderer, new Vector3(300f, 6f, 300f), 0f, Long.MAX_VALUE);
        t.plants().show(renderer, eye, 0f, Long.MAX_VALUE);
        assertThat(t.plants().tufts()).as("the same again").isEqualTo(before);
        high.grassDensity = 0f;
        t.plants().show(renderer, eye, 0f, Long.MAX_VALUE);
        assertThat(t.plants().tufts()).isZero();
        t.release();
        assertThat(family.entities().size).isZero();
    }

    @Test
    void farTreesHaveTheirSimplerModel() {
        TerrainPlantData plants = new TerrainPlantData(128, 128);
        plants.addTree("oak", 0f, 40f, 0f, 1f);
        Terrain t = land(plants);
        t.place(world, null, null);
        t.update(Long.MAX_VALUE);
        Model model = world.get(world.family(TerrainPlants.TreeMark.class).entities().first(), Model.class);
        t.plants().show(renderer, new Vector3(10f, 0f, -20f), 0f, 0L);
        assertThat(model.asset).isEqualTo("model.sign");
        t.plants().show(renderer, new Vector3(10f, 0f, 20f), 0f, 0L);
        assertThat(model.asset).isEqualTo("model.oak");
        t.release();
    }

    @Test
    void askingAndStandingStillMakesNoGarbage() {
        TerrainPlantData plants = meadow();
        Random random = new Random(5);
        for (int i = 0; i < 1500; i++) {
            plants.addTree("oak", random.nextFloat() * 128f - 64f, random.nextFloat() * 128f - 64f, 0f, 1f);
        }
        Terrain t = land(plants);
        t.place(world, null, null);
        t.update(Long.MAX_VALUE);
        Vector3 eye = new Vector3(10f, 6f, 0f);
        t.plants().show(renderer, eye, 0f, Long.MAX_VALUE);
        IntArray near = new IntArray(256);
        Vector3 at = new Vector3();
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long best = Long.MAX_VALUE;
        for (int round = 0; round < 5; round++) {
            long before = threads.getThreadAllocatedBytes(Thread.currentThread().getId());
            for (int i = 0; i < 1000; i++) {
                near.clear();
                t.plants().treesNear(i % 60, 0f, 8f, near);
                if (near.size > 0) {
                    t.plants().treePosition(near.first(), at);
                }
            }
            best = Math.min(best, threads.getThreadAllocatedBytes(Thread.currentThread().getId()) - before);
        }
        assertThat(best).isLessThan(2000L);
        t.release();
    }

    @Test
    void theBuiltInTuftIsAMesh() {
        MeshData tuft = TerrainPlants.tuft(0.5f);
        tuft.check("tuft");
        float high = 0f;
        for (int i = 1; i < tuft.vertexCount * 3; i += 3) {
            high = Math.max(high, tuft.positions[i]);
        }
        assertThat(high).isEqualTo(0.5f, within(0.001f));
    }

    /** As in a game, where entities that a system makes have their components only after it. */
    @Test
    void grassAndTreesComeWhileSystemsRun() {
        TerrainPlantData plants = meadow();
        plants.addTree("oak", 5f, 5f, 0f, 1f);
        Terrain t = land(plants);
        t.place(world, null, null);
        world.addSystem(new TerrainPlantSystem(world, renderer));
        Time time = (Time) Proxy.newProxyInstance(Time.class.getClassLoader(), new Class<?>[] {Time.class},
                (proxy, method, args) -> method.getReturnType() == float.class ? (Object) 0.016f
                        : method.getReturnType() == long.class ? (Object) 1L
                        : method.getReturnType() == boolean.class ? (Object) false : null);
        for (int i = 0; i < 5; i++) {
            world.runPhase(Phase.LATE, time);
        }
        assertThat(t.plants().tufts()).isPositive();
        assertThat(world.family(ModelInstances.class, Transform.class).entities().size).isPositive();
    }
}
