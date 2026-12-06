package dev.ember3d.assets.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.assets.AssetLoadException;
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
