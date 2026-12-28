package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.GdxNativesLoader;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import dev.ember3d.render.internal.ModelPicker;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Clicks go by triangles, and again to what is behind (F3-107); corners for snapping. */
class TrianglePickTest {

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

    private int entity(int i) {
        IntArray all = new IntArray();
        world.entities(all);
        return all.get(i);
    }

    /** Under the table's top, between its legs, stands a box: a hollow arch with something behind it. */
    @Test
    void aClickThroughAHollowThingTakesWhatIsBehindIt() {
        put("model.table", 0f, 0f, 0f);
        put("model.box", 0f, 0f, -5f);
        Ray under = new Ray(new Vector3(0f, 0.2f, 10f), new Vector3(0f, 0f, -1f));
        assertThat(surface.all(under, e -> true)).extracting(SurfacePick.Hit::entity).containsExactly(entity(1));
    }

    @Test
    void whatIsOnTheRayComesInOrderAndClicksGoThroughIt() {
        put("model.box", 0f, 0f, -5f);
        put("model.box", 0f, 0f, 0f);
        List<SurfacePick.Hit> hits = surface.all(new Ray(new Vector3(0f, 0.1f, 10f), new Vector3(0f, 0f, -1f)),
                e -> true);
        assertThat(hits).extracting(SurfacePick.Hit::entity).containsExactly(entity(1), entity(0));
        assertThat(hits.get(0).normal().epsilonEquals(0f, 0f, 1f, 1e-3f)).isTrue();

        List<Integer> found = List.of(7, 4, 9);
        assertThat(Editor.behind(found, -1, false)).isEqualTo(7);
        assertThat(Editor.behind(found, 7, true)).isEqualTo(4);
        assertThat(Editor.behind(found, 9, true)).as("round again").isEqualTo(7);
        assertThat(Editor.behind(found, 7, false)).as("clicked elsewhere").isEqualTo(7);
        assertThat(Editor.behind(List.of(), 7, true)).isEqualTo(-1);
    }

    @Test
    void theCornerNearestToThePointerIsFound() {
        put("model.box", 3f, 0f, 0f);
        TransformTool.View view = new TransformTool.View() {
            @Override
            public Ray ray(float x, float y) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Vector2 onScreen(Vector3 p) {
                return new Vector2(p.x * 100f, p.y * 100f);
            }

            @Override
            public Vector3 direction() {
                return new Vector3(0f, 0f, -1f);
            }
        };
        Vector3 corner = surface.corner(e -> true, null, view, 255f, 45f, 40f);
        assertThat(corner.x).isCloseTo(2.5f, within(1e-3f));
        assertThat(corner.y).isCloseTo(0.5f, within(1e-3f));
        assertThat(surface.corner(e -> true, null, view, 300f, 0f, 40f)).as("too far from all").isNull();
    }

    /** The spec's 50 ms for a click among 5000 objects. */
    @Test
    @Tag("timing")
    void aClickAmongFiveThousandIsQuick() {
        for (int i = 0; i < 5000; i++) {
            put("model.box", i % 100 * 2f, 0f, i / 100 * -2f);
        }
        Ray ray = new Ray(new Vector3(-10f, 10f, 10f), new Vector3(1f, -0.4f, -1f).nor());
        double best = Double.MAX_VALUE;
        for (int round = 0; round < 5; round++) {
            long start = System.nanoTime();
            surface.all(ray, e -> true);
            best = Math.min(best, (System.nanoTime() - start) / 1e6);
        }
        assertThat(best).isLessThan(50.0);
    }
}
