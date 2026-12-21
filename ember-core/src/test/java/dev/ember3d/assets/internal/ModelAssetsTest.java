package dev.ember3d.assets.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.assets.AssetLoadException;
import dev.ember3d.assets.ModelGeometry;
import dev.ember3d.assets.ModelNode;
import java.util.ArrayList;
import java.util.List;
import net.mgsx.gltf.scene3d.scene.SceneAsset;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** glTF models as manifest assets (F3-010), loaded headless from {@code assets-test/models/}. */
class ModelAssetsTest {

    private static final FileHandleResolver RESOLVER =
            path -> Gdx.files.internal(path.startsWith("assets-test/") ? path : "assets-test/" + path);
    private static final String MANIFEST = """
            { "version": 1, "assets": [
              { "id": "model.crate", "path": "models/crate.gltf", "type": "model", "group": "models" },
              { "id": "model.column", "path": "models/column.gltf", "type": "model", "group": "models" },
              { "id": "model.crate.external", "path": "models/crate-external.gltf", "type": "model", "group": "models" },
              { "id": "model.crate.glb", "path": "models/crate.glb", "type": "model", "group": "models" },
              { "id": "model.missing", "path": "models/missing.gltf", "type": "model", "group": "extra",
                "optional": true }
            ] }
            """;

    private GdxAssets assets;

    @BeforeAll
    static void headlessLibgdx() {
        HeadlessGdx.install();
    }

    @AfterAll
    static void clearLibgdx() {
        HeadlessGdx.clear();
    }

    @AfterEach
    void tearDown() {
        if (assets != null) {
            assets.dispose();
        }
    }

    private GdxAssets load(String group) {
        assets = new GdxAssets(AssetManifest.parse(MANIFEST, "test manifest"), RESOLVER);
        assets.loadGroup(group).finish();
        return assets;
    }

    @Test
    void loadsEmbeddedExternalAndBinaryGltfInOneGroup() {
        load("models");

        for (String id : List.of("model.crate", "model.crate.external", "model.crate.glb")) {
            SceneAsset crate = assets.get(id, SceneAsset.class);
            assertThat(crate.scene.model.meshes).as(id).hasSize(1);
            assertThat(crate.scene.model.meshes.first().getNumVertices()).as(id + " vertices").isEqualTo(36);
            assertThat(parts(crate)).as(id + " parts").allSatisfy(part -> assertThat(part.bones).isNull());
        }
    }

    @Test
    void twoModelsInOneGroupKeepTheirOwnSkinsAsS301Required() {
        load("models");

        SceneAsset column = assets.get("model.column", SceneAsset.class);
        List<NodePart> skinned = parts(column).stream().filter(part -> part.invBoneBindTransforms != null).toList();
        assertThat(skinned).hasSize(1);
        assertThat(skinned.get(0).invBoneBindTransforms.size).isEqualTo(2);
        for (Node bone : skinned.get(0).invBoneBindTransforms.keys()) {
            assertThat(bone).as("a bone of the column's skin").isNotNull();
        }
        assertThat(column.animations).extracting(a -> a.id).containsExactly("bend");
        assertThat(parts(assets.get("model.crate", SceneAsset.class)))
                .as("the static crate loaded before it has no skin").allSatisfy(p -> assertThat(p.bones).isNull());
    }

    @Test
    void aModelsNodesAreListedParentsFirst() {
        load("models");

        List<ModelNode> nodes = ModelNode.read(assets, "model.column");
        assertThat(nodes).isNotEmpty();
        assertThat(nodes).extracting(ModelNode::mesh).contains(true, false);
        for (int i = 0; i < nodes.size(); i++) {
            assertThat(nodes.get(i).parent()).isBetween(-1, i - 1);
        }
    }

    @Test
    void anyFileCanBeReadAsBytes() {
        assets = new GdxAssets(AssetManifest.parse("""
                { "version": 1, "assets": [
                  { "id": "nav.crate", "path": "models/crate.glb", "type": "binary", "group": "all" },
                  { "id": "nav.missing", "path": "models/missing.navmesh", "type": "binary", "group": "all",
                    "optional": true }
                ] }
                """, "test manifest"), RESOLVER);
        assets.loadGroup("all").finish();

        assertThat(assets.get("nav.crate", byte[].class)).startsWith('g', 'l', 'T', 'F')
                .hasSize((int) RESOLVER.resolve("models/crate.glb").length());
        assertThat(assets.get("nav.missing", byte[].class)).isEmpty();
    }

    @Test
    void aMissingOptionalModelIsAnEmptyModel() {
        load("extra");

        SceneAsset missing = assets.get("model.missing", SceneAsset.class);
        assertThat(missing.scene.model.nodes).isEmpty();
        assertThat(assets.isLoaded("model.missing")).isTrue();
    }

    @Test
    void aModelMustBeAGltfOrGlbFile() {
        AssetLoadException e = catchThrowableOfType(AssetLoadException.class, () -> AssetManifest.parse("""
                { "version": 1, "assets": [
                  { "id": "model.box", "path": "models/box.obj", "type": "model", "group": "global" }
                ] }
                """, "manifest.json"));

        assertThat(e.problems()).containsExactly(
                "assets[0] (\"model.box\"): a model must be a .gltf or .glb file (was models/box.obj)");
    }

    @Test
    void theTrianglesOfAModelCanBeReadAsNumbers() {
        load("models");

        ModelGeometry crate = ModelGeometry.read(assets, "model.crate");

        assertThat(crate.indices.length).isEqualTo(36);
        assertThat(crate.vertices.length % 3).isZero();
        BoundingBox box = new BoundingBox().inf();
        for (int i = 0; i < crate.vertices.length; i += 3) {
            box.ext(crate.vertices[i], crate.vertices[i + 1], crate.vertices[i + 2]);
        }
        BoundingBox drawn = assets.get("model.crate", SceneAsset.class).scene.model.calculateBoundingBox(
                new BoundingBox());
        assertThat(box.min.dst(drawn.min) + box.max.dst(drawn.max)).isLessThan(1e-4f);
        assertThat(volume(crate)).as("counter-clockwise seen from outside")
                .isCloseTo(box.getWidth() * box.getHeight() * box.getDepth(), within(1e-3f));
        assertThatThrownBy(() -> ModelGeometry.read(assets, "model.nothing"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("model.nothing");
    }

    /** The volume a closed mesh encloses, positive when its triangles face outwards. */
    private static float volume(ModelGeometry g) {
        float sum = 0f;
        Vector3[] c = {new Vector3(), new Vector3(), new Vector3()};
        for (int i = 0; i < g.indices.length; i += 3) {
            for (int k = 0; k < 3; k++) {
                int v = g.indices[i + k] * 3;
                c[k].set(g.vertices[v], g.vertices[v + 1], g.vertices[v + 2]);
            }
            sum += c[0].dot(c[1].crs(c[2])) / 6f;
        }
        return sum;
    }

    private static List<NodePart> parts(SceneAsset asset) {
        List<NodePart> out = new ArrayList<>();
        collect(asset.scene.model.nodes, out);
        return out;
    }

    private static void collect(Iterable<Node> nodes, List<NodePart> out) {
        for (Node node : nodes) {
            for (NodePart part : node.parts) {
                out.add(part);
            }
            collect(node.getChildren(), out);
        }
    }
}
