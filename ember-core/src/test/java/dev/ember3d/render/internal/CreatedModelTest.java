package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.assets.MeshData;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import dev.ember3d.render.QualityTier;
import dev.ember3d.HeadlessGdx;
import net.mgsx.gltf.scene3d.scene.SceneAsset;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Models made from code (F3-078): created, drawn by the world pass, rewritten in place, unloaded. */
class CreatedModelTest {

    GdxAssets assets;
    final World world = new World(false);
    final MaterialLibrary library = new MaterialLibrary(QualityTier.LOW_POLY, true);
    final WorldPass pass = new WorldPass(library, new EnvironmentStage(
            new dev.ember3d.render.Lighting(), com.badlogic.gdx.graphics.Color.BLACK, () -> null, () -> true));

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
        assets = new GdxAssets(AssetManifest.parse(MaterialLibraryTest.MANIFEST, "test manifest"),
                MaterialLibraryTest.RESOLVER);
        assets.loadGroup("s").finish();
        pass.bind(world, assets);
    }

    @AfterEach
    void tearDown() {
        assets.dispose();
    }

    /** A square of 2 × 2 cells of 1 m (9 vertices, 8 triangles), every vertex at {@code height}. */
    static MeshData square(float height) {
        MeshData m = new MeshData(9, 24, false);
        for (int z = 0, v = 0; z < 3; z++) {
            for (int x = 0; x < 3; x++, v++) {
                m.positions[v * 3] = x;
                m.positions[v * 3 + 1] = height;
                m.positions[v * 3 + 2] = z;
                m.normals[v * 3 + 1] = 1f;
                m.colours[v * 4] = 0.5f;
                m.colours[v * 4 + 1] = 0.25f;
                m.colours[v * 4 + 2] = 0.125f;
                m.colours[v * 4 + 3] = 1f;
            }
        }
        for (int z = 0, i = 0; z < 2; z++) {
            for (int x = 0; x < 2; x++) {
                short a = (short) (z * 3 + x);
                short b = (short) (a + 1);
                short c = (short) (a + 3);
                short d = (short) (a + 4);
                short[] t = {a, c, b, b, c, d};
                System.arraycopy(t, 0, m.indices, i, 6);
                i += 6;
            }
        }
        return m;
    }

    private int entity(Model model) {
        int e = world.create();
        world.add(e, new Transform());
        world.add(e, model);
        return e;
    }

    private static Mesh meshOf(SceneAsset asset) {
        return asset.scene.model.meshes.first();
    }

    @Test
    void aMadeModelIsAModelAssetThatTheWorldPassDrawsWithTheComponentsMaterial() {
        assets.createModel("ground.test", square(2f));

        assertThat(assets.contains("ground.test")).isTrue();
        assertThat(assets.isLoaded("ground.test")).isTrue();
        assertThat(assets.type("ground.test")).isEqualTo("model");
        SceneAsset asset = assets.get("ground.test", SceneAsset.class);
        Mesh mesh = meshOf(asset);
        assertThat(mesh.getNumVertices()).isEqualTo(9);
        assertThat(mesh.getNumIndices()).isEqualTo(24);
        float[] v = new float[mesh.getNumVertices() * mesh.getVertexSize() / 4];
        mesh.getVertices(v);
        assertThat(v).as("position, normal and colour of vertex 4").startsWith(0f, 2f, 0f, 0f, 1f, 0f, 0.5f, 0.25f,
                0.125f, 1f, 1f, 2f, 0f);

        Model model = new Model("ground.test");
        model.material = "material.painted";
        WorldPass.Drawn d = new WorldPass.Drawn(asset);
        assertThat(pass.parts(entity(model), d, model, library.stamp())).isTrue();
        assertThat(d.parts).hasSize(1);
        assertThat(d.parts.first().material.id()).isEqualTo("material.painted");
        assertThat(d.lights.localY).as("bounds from the mesh").isEqualTo(2f);
        assertThat(d.lights.localX).isEqualTo(1f);
    }

    @Test
    void anUpdateRewritesTheSameMeshAndNewDrawingsGetBoundsThatFit() {
        assets.createModel("ground.test", square(2f));
        SceneAsset asset = assets.get("ground.test", SceneAsset.class);
        Mesh mesh = meshOf(asset);
        int made = GdxAssets.madeMeshes();

        MeshData raised = square(5f);
        raised.positions[4 * 3 + 1] = 9f;
        assets.updateModel("ground.test", raised);

        assertThat(GdxAssets.madeMeshes()).as("no GL mesh made").isEqualTo(made);
        assertThat(meshOf(assets.get("ground.test", SceneAsset.class))).isSameAs(mesh);
        float[] v = new float[mesh.getNumVertices() * mesh.getVertexSize() / 4];
        mesh.getVertices(v);
        assertThat(v[4 * 10 + 1]).isEqualTo(9f);
        WorldPass.Drawn d = new WorldPass.Drawn(asset);
        BoundingBox box = d.scene.modelInstance.calculateBoundingBox(new BoundingBox());
        assertThat(box.min.y).isEqualTo(5f);
        assertThat(box.max.y).isEqualTo(9f);
        assertThat(box.getCenter(new Vector3()).y).isEqualTo(7f);
    }

    @Test
    void anUpdateOfAnotherSizeOrAnUnknownIdIsRefused() {
        assets.createModel("ground.test", square(2f));
        MeshData smaller = square(1f);
        smaller.indexCount = 18;

        assertThatThrownBy(() -> assets.updateModel("ground.test", smaller))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Model \"ground.test\" cannot be rewritten: made with 9 vertices and 24 indices, given 9 "
                        + "and 18");
        MeshData withUvs = square(1f);
        withUvs.uvs = new float[18];
        assertThatThrownBy(() -> assets.updateModel("ground.test", withUvs))
                .hasMessageEndingWith("made without texture coordinates, given some");
        assertThatThrownBy(() -> assets.updateModel("ground.other", square(1f)))
                .hasMessage("No model was made under \"ground.other\"");
    }

    @Test
    void takenIdsAndMeshesThatDoNotFitTheirCountsAreRefused() {
        assets.createModel("ground.test", square(2f));

        assertThatThrownBy(() -> assets.createModel("ground.test", square(1f)))
                .hasMessage("Model id \"ground.test\" is taken by a made model; unload it first");
        assertThatThrownBy(() -> assets.createModel("model.crate", square(1f)))
                .hasMessage("Model id \"model.crate\" is taken by the manifest");
        MeshData short1 = square(1f);
        short1.colours = new float[8];
        assertThatThrownBy(() -> assets.createModel("ground.bad", short1))
                .hasMessage("Mesh of model \"ground.bad\": colours holds 8 values, needs 36");
        MeshData odd = square(1f);
        odd.indexCount = 23;
        assertThatThrownBy(() -> assets.createModel("ground.bad", odd))
                .hasMessage("Mesh of model \"ground.bad\": the index count must be a multiple of 3 and at least 3 (was "
                        + "23)");
        assertThat(assets.contains("ground.bad")).isFalse();
    }

    @Test
    void anInstancedGroupTakesTheNewModelWhenAnIdIsUsedAgainAndKeepsItWhenAnotherIsUnloaded() {
        assets.createModel("ground.test", square(2f));
        assets.createModel("ground.other", square(2f));
        Model model = new Model("ground.test");
        model.material = "material.painted";
        model.instanced = true;
        model.visible = false;
        int entity = entity(model);
        pass.addInstance(entity, model, pass.modelStamp(), library.stamp(), 1f);
        InstancedGroup group = pass.groups.get("ground.test").get("material.painted");
        WorldPass.Drawn first = group.template;

        assets.unload("ground.other");
        pass.addInstance(entity, model, pass.modelStamp(), library.stamp(), 1f);
        assertThat(group.template).isSameAs(first);

        assets.unload("ground.test");
        assets.createModel("ground.test", square(3f));
        pass.addInstance(entity, model, pass.modelStamp(), library.stamp(), 1f);
        assertThat(group.template.asset).isSameAs(assets.get("ground.test", SceneAsset.class));
    }

    @Test
    void unloadingFreesTheIdAndWithUvsTheMeshHasTextureCoordinates() {
        assets.createModel("ground.test", square(2f));
        assets.unload("ground.test");

        assertThat(assets.contains("ground.test")).isFalse();
        assertThat(assets.isLoaded("ground.test")).isFalse();
        assertThatThrownBy(() -> assets.unload("ground.test")).hasMessage("No model was made under \"ground.test\"");

        MeshData uv = square(1f);
        uv.uvs = new float[18];
        uv.uvs[17] = 0.75f;
        assets.createModel("ground.test", uv);
        Mesh mesh = meshOf(assets.get("ground.test", SceneAsset.class));
        assertThat(mesh.getVertexSize()).isEqualTo(12 * 4);
        float[] v = new float[mesh.getNumVertices() * 12];
        mesh.getVertices(v);
        assertThat(v[8 * 12 + 11]).isEqualTo(0.75f);
        assertThatThrownBy(() -> assets.get("ground.test", com.badlogic.gdx.graphics.Texture.class))
                .hasMessage("Asset \"ground.test\" is a model made from code, not a Texture");
    }
}
