package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import com.sun.management.ThreadMXBean;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import dev.ember3d.render.PickHit;
import java.lang.management.ManagementFactory;
import java.util.function.IntPredicate;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Picking with rays against model boxes (F3-020), with the 1 m crate (x, z -0.5..0.5, y 0..1) loaded headless. */
class PickingTest {

    private static final FileHandleResolver RESOLVER =
            path -> Gdx.files.internal(path.startsWith("assets-test/") ? path : "assets-test/" + path);
    private static final String MANIFEST = """
            { "version": 1, "assets": [
              { "id": "model.crate", "path": "models/crate.gltf", "type": "model", "group": "models" },
              { "id": "model.later", "path": "models/column.gltf", "type": "model", "group": "later" },
              { "id": "level.test", "path": "levels/level-test.gltf", "type": "model", "group": "models" }
            ] }
            """;

    private GdxAssets assets;
    private final World world = new World(true);
    private final ModelPicker picker = new ModelPicker();
    private final PickHit hit = new PickHit();
    private final Ray ray = new Ray();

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
        assets.loadGroup("models").finish();
        picker.bind(assets);
    }

    @AfterEach
    void tearDown() {
        assets.dispose();
    }

    private int crate(float x, float y, float z) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, y, z);
        world.add(e, new Model("model.crate"));
        return e;
    }

    @Test
    void aRayAtTheCrateHitsItsNearFace() {
        int crate = crate(0f, 0f, 0f);
        ray.set(0f, 0.5f, -10f, 0f, 0f, 1f);

        assertThat(picker.pick(world, ray, hit)).isTrue();

        assertThat(hit.entity).isEqualTo(crate);
        assertThat(hit.distance).isCloseTo(9.5f, within(0.001f));
        assertThat(hit.point.z).isCloseTo(-0.5f, within(0.001f));
        assertThat(hit.point.y).isCloseTo(0.5f, within(0.001f));
    }

    @Test
    void aRayBesideOrPointingAwayMisses() {
        crate(0f, 0f, 0f);
        ray.set(0.6f, 0.5f, -10f, 0f, 0f, 1f);
        assertThat(picker.pick(world, ray, hit)).isFalse();
        assertThat(hit.entity).isEqualTo(World.NONE);

        ray.set(0f, 0.5f, -10f, 0f, 0f, -1f);   // the crate is behind the origin
        assertThat(picker.pick(world, ray, hit)).isFalse();
    }

    @Test
    void aRayStartingInsideHitsAtDistanceZero() {
        int crate = crate(0f, 0f, 0f);
        ray.set(0f, 0.5f, 0f, 1f, 0f, 0f);

        assertThat(picker.pick(world, ray, hit)).isTrue();
        assertThat(hit.entity).isEqualTo(crate);
        assertThat(hit.distance).isZero();
    }

    @Test
    void theNearestOfTwoWinsAndTheFilterAndHiddenModelsAreRespected() {
        int far = crate(0f, 0f, 5f);
        int near = crate(0f, 0f, 2f);
        ray.set(0f, 0.5f, -10f, 0f, 0f, 1f);

        assertThat(picker.pick(world, ray, hit)).isTrue();
        assertThat(hit.entity).isEqualTo(near);

        IntPredicate notNear = e -> e != near;
        assertThat(picker.pick(world, ray, notNear, hit)).isTrue();
        assertThat(hit.entity).isEqualTo(far);

        world.get(near, Model.class).visible = false;
        assertThat(picker.pick(world, ray, hit)).isTrue();
        assertThat(hit.entity).isEqualTo(far);
    }

    @Test
    void rotatedAndScaledEntitiesArePickedByTheirOrientedBox() {
        int crate = crate(0f, 0f, 0f);
        world.get(crate, Transform.class).rotation.setEulerAngles(45f, 0f, 0f);   // a diamond seen from above
        // straight down at (0.6, 0.6): inside the axis-aligned box around the diamond (x, z up to 0.707), outside
        // the diamond itself (|x| + |z| <= 0.707)
        ray.set(0.6f, 10f, 0.6f, 0f, -1f, 0f);
        assertThat(picker.pick(world, ray, hit)).isFalse();
        ray.set(0.3f, 10f, 0.3f, 0f, -1f, 0f);
        assertThat(picker.pick(world, ray, hit)).isTrue();
        assertThat(hit.distance).isCloseTo(9f, within(0.001f));
        // through the diamond's middle: the near corner sits at z = -0.707
        ray.set(0f, 0.5f, -10f, 0f, 0f, 1f);
        assertThat(picker.pick(world, ray, hit)).isTrue();
        assertThat(hit.distance).isCloseTo(10f - 0.7071f, within(0.001f));

        world.get(crate, Transform.class).rotation.idt();
        world.get(crate, Transform.class).scale.set(4f, 1f, 1f);   // x -2..2
        ray.set(1.8f, 0.5f, -10f, 0f, 0f, 1f);
        assertThat(picker.pick(world, ray, hit)).isTrue();
    }

    @Test
    void boundsAreTheWorldBoxOfTheEntity() {
        int crate = crate(10f, 2f, -3f);
        Transform t = world.get(crate, Transform.class);
        t.scale.set(2f, 3f, 1f);
        t.rotation.setEulerAngles(90f, 0f, 0f);   // yaw 90: local X becomes world -Z
        BoundingBox box = new BoundingBox();

        assertThat(picker.bounds(world, crate, box)).isTrue();

        assertThat(box.min.x).isCloseTo(9.5f, within(0.001f));
        assertThat(box.max.x).isCloseTo(10.5f, within(0.001f));
        assertThat(box.min.y).isCloseTo(2f, within(0.001f));
        assertThat(box.max.y).isCloseTo(5f, within(0.001f));
        assertThat(box.min.z).isCloseTo(-4f, within(0.001f));
        assertThat(box.max.z).isCloseTo(-2f, within(0.001f));

        BoundingBox local = new BoundingBox();
        Matrix4 transform = new Matrix4();
        assertThat(picker.localBounds(world, crate, local, transform)).isTrue();
        assertThat(local.max).isEqualTo(new Vector3(0.5f, 1f, 0.5f));
        assertThat(transform.getTranslation(new Vector3())).isEqualTo(new Vector3(10f, 2f, -3f));
    }

    @Test
    void aModelNodeUsesOnlyThatNodesBoxWithoutItsTransformOrChildren() {
        int pillar = world.create();
        world.add(pillar, new Transform()).teleport(5f, 0f, 0f);
        Model model = world.add(pillar, new Model("level.test"));
        model.node = "pillar";   // F3-021: the unit box, its node scale (1, 3, 2) not applied
        BoundingBox box = new BoundingBox();

        assertThat(picker.bounds(world, pillar, box)).isTrue();
        assertThat(box.min).isEqualTo(new Vector3(4.5f, 0f, -0.5f));
        assertThat(box.max).isEqualTo(new Vector3(5.5f, 1f, 0.5f));

        model.node = "group";   // an empty node: its child "pillar" is not part of it
        assertThat(picker.bounds(world, pillar, box)).isFalse();
        model.node = null;      // the whole level: much bigger
        assertThat(picker.bounds(world, pillar, box)).isTrue();
        assertThat(box.getWidth()).isGreaterThan(9f);
        ray.set(5f, 0.5f, -10f, 0f, 0f, 1f);
        model.node = "pillar";
        assertThat(picker.pick(world, ray, hit)).isTrue();
        assertThat(hit.distance).isCloseTo(9.5f, within(0.001f));
    }

    @Test
    void entitiesWithoutAModelOrALoadedAssetHaveNoBounds() {
        int bare = world.create();
        world.add(bare, new Transform());
        int unloaded = world.create();
        world.add(unloaded, new Transform());
        world.add(unloaded, new Model("model.later"));
        BoundingBox box = new BoundingBox();

        assertThat(picker.bounds(world, bare, box)).isFalse();
        assertThat(picker.bounds(world, unloaded, box)).isFalse();
        ray.set(0f, 0.5f, -10f, 0f, 0f, 1f);
        assertThat(picker.pick(world, ray, hit)).as("an unloaded model cannot be picked").isFalse();

        assets.loadGroup("later").finish();
        assertThat(picker.bounds(world, unloaded, box)).as("found once its group is loaded").isTrue();
    }

    @Test
    void theBoxCacheFollowsTheAssetGeneration() {
        crate(0f, 0f, 0f);
        ray.set(0f, 0.5f, -10f, 0f, 0f, 1f);
        assertThat(picker.pick(world, ray, hit)).isTrue();

        int generation = assets.generation();
        assets.reload(assets.entriesForChange("models/crate.gltf"));   // hot reload: the next pick recomputes the box

        assertThat(assets.generation()).isNotEqualTo(generation);
        assertThat(picker.pick(world, ray, hit)).isTrue();
        assertThat(hit.distance).isCloseTo(9.5f, within(0.001f));
    }

    @Test
    void pickingAllocatesNothingAfterTheFirstCall() {
        for (int i = 0; i < 50; i++) {
            crate(i * 2f, 0f, 0f);
        }
        ray.set(-10f, 0.5f, 0f, 1f, 0f, 0f);
        for (int i = 0; i < 2_000; i++) {
            picker.pick(world, ray, hit);   // warm-up (JIT)
        }
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = Long.MAX_VALUE;
        for (int batch = 0; batch < 3; batch++) {   // the JVM itself leaves some bytes now and then
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 1_000; i++) {
                picker.pick(world, ray, hit);
            }
            allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - before);
        }

        assertThat(allocated).isZero();
    }

    @Test
    @Tag("timing")
    void aPickOverFourHundredModelsTakesUnderATenthOfAMillisecond() {
        for (int i = 0; i < 400; i++) {
            crate((i % 20) * 2f, 0f, (i / 20) * 2f);
        }
        ray.set(-10f, 0.5f, 18f, 1f, 0f, 0f);   // along the tenth row
        for (int i = 0; i < 5_000; i++) {
            picker.pick(world, ray, hit);   // warm-up (JIT)
        }
        // the best of five batches: other work on a busy build machine only slows some batches down
        double millis = Double.MAX_VALUE;
        int runs = 2_000;
        for (int batch = 0; batch < 5; batch++) {
            long start = System.nanoTime();
            for (int i = 0; i < runs; i++) {
                picker.pick(world, ray, hit);
            }
            millis = Math.min(millis, (System.nanoTime() - start) / 1e6 / runs);
        }
        System.out.printf("pick over 400 models: %.4f ms%n", millis);

        assertThat(millis).isLessThan(0.1);
        assertThat(hit.entity).isNotEqualTo(World.NONE);
    }
}
