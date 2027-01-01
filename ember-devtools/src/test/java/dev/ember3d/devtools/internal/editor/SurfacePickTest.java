package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.collision.Collider;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import dev.ember3d.render.internal.ModelPicker;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Where a dragged asset lands (F3-106, ED-060): on triangles, not on the boxes around models. */
class SurfacePickTest {

    private static final Path MODELS = Path.of("../demos/demo-physics/core/assets/models").toAbsolutePath();
    private static final String MANIFEST = """
            { "version": 1, "assets": [
              { "id": "model.box", "path": "box.gltf", "type": "model", "group": "all" },
              { "id": "model.table", "path": "table.gltf", "type": "model", "group": "all" }
            ] }
            """;

    private final World world = new World(true);
    private final ModelPicker picker = new ModelPicker();
    private final Vector3 out = new Vector3();
    private GdxAssets assets;
    private SurfacePick surface;

    @BeforeEach
    void load() {
        GdxNativesLoader.load();
        Gdx.gl30 = (GL30) Proxy.newProxyInstance(GL30.class.getClassLoader(), new Class<?>[] {GL30.class},
                (proxy, method, args) -> method.getReturnType() == int.class ? (Object) 1
                        : method.getReturnType() == boolean.class ? (Object) false : null);
        Gdx.gl20 = Gdx.gl30;
        Gdx.gl = Gdx.gl20;
        assets = new GdxAssets(AssetManifest.parse(MANIFEST, "test manifest"),
                path -> new FileHandle(MODELS.resolve(path).toFile()));
        assets.loadGroup("all").finish();
        picker.bind(assets);
        surface = new SurfacePick(world, assets, picker);
    }

    @AfterEach
    void clear() {
        assets.dispose();
        Gdx.gl = null;
        Gdx.gl20 = null;
        Gdx.gl30 = null;
    }

    private Transform put(String model, float x, float y, float z) {
        int e = world.create();
        Transform t = world.add(e, new Transform());
        t.teleport(x, y, z);
        world.add(e, new Model(model));
        return t;
    }

    private boolean down(float x, float z) {
        return surface.find(new Ray(new Vector3(x, 20f, z), new Vector3(0f, -1f, 0f)), e -> true, out);
    }

    @Test
    void aTurnedBoxIsHitOnItsSlope() {
        put("model.box", 0f, 0f, 0f).rotation.setEulerAngles(0f, 0f, 45f);
        assertThat(down(0f, 0f)).isTrue();
        assertThat(out.y).isCloseTo((float) Math.sqrt(0.5), within(0.001f));   // its edge
        assertThat(down(0.3f, 0f)).isTrue();
        assertThat(out.y).isCloseTo((float) Math.sqrt(0.5) - 0.3f, within(0.001f));   // the box around it is higher
        assertThat(down(5f, 0f)).isFalse();
    }

    @Test
    void theNearestSurfaceCountsAndTheDraggedOneDoesNot() {
        put("model.box", 0f, 0f, 0f);
        put("model.box", 0f, 3f, 0f);
        assertThat(down(0f, 0f)).isTrue();
        assertThat(out.y).isCloseTo(3.5f, within(0.001f));
        int[] ghost = {World.NONE};
        IntArray all = new IntArray();
        world.entities(all);
        ghost[0] = all.get(1);
        assertThat(surface.find(new Ray(new Vector3(0f, 20f, 0f), new Vector3(0f, -1f, 0f)), e -> e != ghost[0], out))
                .isTrue();
        assertThat(out.y).isCloseTo(0.5f, within(0.001f));
    }

    /** F3-169: the triangles of models, and how large things are. */
    @Test
    void aBoxGoesUnderATableAndStopsAtItsTop() {
        put("model.table", 0f, 0f, 0f);
        SolidShape small = ContactsTest.shape(0.2f, 0.2f, 0.2f, new com.badlogic.gdx.math.Quaternion());
        Contacts contacts = surface.contacts(e -> true);
        assertThat(contacts.sweep(small, new Vector3(0f, 0.12f, 9f), new Vector3(0f, 0f, -18f))).isNull();
        Contacts.Touch top = contacts.sweep(small, new Vector3(0f, 5f, 0f), new Vector3(0f, -5f, 0f));
        assertThat(down(0f, 0f)).isTrue();
        assertThat(5f - 5f * top.share() - 0.1f).isCloseTo(out.y, within(1e-3f));
        assertThat(surface.contacts(e -> false).sweep(small, new Vector3(0f, 5f, 0f), new Vector3(0f, -5f, 0f)))
                .isNull();
    }

    @Test
    void aColliderSaysHowWideAThingIsAndItsModelHowHigh() {
        Transform t = put("model.box", 2f, 1f, 0f);
        t.scale.set(1f, 3f, 1f);
        IntArray all = new IntArray();
        world.entities(all);
        SolidShape model = SolidShape.of(world, all, Vector3.Zero, picker, null);
        assertThat(model.bounds().min.epsilonEquals(1.5f, -0.5f, -0.5f, 1e-4f)).isTrue();
        Collider collider = world.add(all.get(0), new Collider());
        collider.radius = 0.2f;
        SolidShape planar = SolidShape.of(world, all, new Vector3(2f, 0f, 0f), picker, null);
        assertThat(planar.bounds().min.epsilonEquals(-0.2f, -0.5f, -0.2f, 1e-4f)).isTrue();
        assertThat(planar.bounds().max.epsilonEquals(0.2f, 2.5f, 0.2f, 1e-4f)).isTrue();
        collider.trigger = true;
        assertThat(SolidShape.of(world, all, Vector3.Zero, picker, null).largest()).isCloseTo(3f, within(1e-4f));
    }

    /** ember-physics is not known here: a component of its name and fields stands for it. */
    public static final class RigidBody {
        public Shape shape = Shape.BOX;
        public final Vector3 halfExtents = new Vector3(0.5f, 0.25f, 0.5f);
        public final Vector3 offset = new Vector3(0f, 0.25f, 0f);
        public float radius = 0.3f;
        public float height = 2f;
        public boolean trigger;

        public enum Shape { BOX, CAPSULE, MESH }
    }

    @Test
    void aBodySaysHowLargeAThingIs() {
        ComponentRegistry registry = new ComponentRegistry().register(RigidBody.class, RigidBody::new);
        put("model.box", 0f, 0f, 0f).scale.set(2f, 2f, 2f);
        IntArray all = new IntArray();
        world.entities(all);
        RigidBody body = world.add(all.get(0), new RigidBody());
        SolidShape box = SolidShape.of(world, all, Vector3.Zero, picker, registry);
        assertThat(box.bounds().min.epsilonEquals(-1f, 0f, -1f, 1e-4f)).as(box.toString()).isTrue();
        assertThat(box.bounds().max.epsilonEquals(1f, 1f, 1f, 1e-4f)).isTrue();
        body.shape = RigidBody.Shape.CAPSULE;
        body.offset.setZero();
        assertThat(SolidShape.of(world, all, Vector3.Zero, picker, registry).bounds().max
                .epsilonEquals(0.6f, 2f, 0.6f, 1e-4f)).isTrue();
        body.shape = RigidBody.Shape.MESH;   // as large as its model
        assertThat(SolidShape.of(world, all, Vector3.Zero, picker, registry).bounds().max
                .epsilonEquals(1f, 1f, 1f, 1e-4f)).isTrue();
    }

    @Test
    void aRayBetweenTheLegsOfATableGoesThrough() {
        put("model.table", 0f, 0f, 0f);
        Ray under = new Ray(new Vector3(0f, 0.2f, 10f), new Vector3(0f, 0f, -1f));
        assertThat(surface.find(under, e -> true, out)).isFalse();
        assertThat(down(0f, 0f)).isTrue();
        assertThat(out.y).isGreaterThan(0.4f);
    }
}
