package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.render.Material;
import dev.ember3d.render.QualityTier;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Shader and material assets through the library (F3-011), loaded headless from {@code assets-test/shaders/}. */
class MaterialLibraryTest {

    static final FileHandleResolver RESOLVER =
            path -> Gdx.files.internal(path.startsWith("assets-test/") ? path : "assets-test/" + path);
    static final String MANIFEST = """
            { "version": 1, "assets": [
              { "id": "shader.water", "path": "shaders/water.shader.json", "type": "shader", "group": "s" },
              { "id": "shader.semireal", "path": "shaders/semireal.shader.json", "type": "shader", "group": "s" },
              { "id": "shader.cycle", "path": "shaders/cycle.shader.json", "type": "shader", "group": "s" },
              { "id": "glsl.water.frag", "path": "shaders/water.frag", "type": "glsl", "group": "s" },
              { "id": "glsl.waves.glsl", "path": "shaders/waves.glsl", "type": "glsl", "group": "s" },
              { "id": "glsl.a.glsl", "path": "shaders/a.glsl", "type": "glsl", "group": "s" },
              { "id": "glsl.b.glsl", "path": "shaders/b.glsl", "type": "glsl", "group": "s" },
              { "id": "material.water", "path": "shaders/water.material.json", "type": "material", "group": "s" },
              { "id": "material.typo", "path": "shaders/typo.material.json", "type": "material", "group": "s" },
              { "id": "material.painted", "path": "shaders/painted.material.json", "type": "material", "group": "s" },
              { "id": "model.crate", "path": "models/crate.gltf", "type": "model", "group": "s" },
              { "id": "model.crate.named", "path": "models/crate-named.gltf", "type": "model", "group": "s" },
              { "id": "model.crate.extras", "path": "models/crate-extras.gltf", "type": "model", "group": "s" }
            ] }
            """;

    GdxAssets assets;
    final MaterialLibrary library = new MaterialLibrary(QualityTier.LOW_POLY, true);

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
        assets.loadGroup("s").finish();
        library.bind(assets);
    }

    @AfterEach
    void tearDown() {
        assets.dispose();
    }

    @Test
    void anAssetMaterialHasTypedValuesRenderStateAndIsShared() {
        Material water = library.get("material.water");

        assertThat(water.id()).isEqualTo("material.water");
        assertThat(water.shader()).isEqualTo("shader.water");
        assertThat(water.getFloat("waveSpeed")).isEqualTo(0.8f);
        assertThat(water.getColor("deep", new Color())).isEqualTo(Color.valueOf("000080ff"));
        assertThat(water.getColor("shallow", new Color())).as("the shader's default")
                .isEqualTo(Color.valueOf("5fd3e8ff"));
        assertThat(water.getTexture("normals")).isNull();
        assertThat(water.blend()).isEqualTo(Material.Blend.ALPHA);
        assertThat(water.cull()).isEqualTo(Material.Cull.NONE);
        assertThat(water.depthWrite()).isFalse();
        assertThat(water.queue()).isEqualTo(2);
        assertThat(library.get("material.water")).isSameAs(water);
        assertThatThrownBy(() -> library.destroy(water))
                .hasMessage("material.water is an asset material; only materials from create() are destroyed");
    }

    /** The editor's unsaved changes (F3-107). */
    @Test
    void aPreviewReplacesTheFilesContentUntilItIsTakenBack() {
        int stamp = library.stamp();
        library.preview("material.water", new JsonReader().parse(
                "{ \"version\": 1, \"shader\": \"ember.toon\", \"params\": { \"bands\": 5 }, \"cull\": \"front\" }"));
        assertThat(library.stamp()).as("models ask again").isGreaterThan(stamp);
        assertThat(library.get("material.water").shader()).isEqualTo("ember.toon");
        assertThat(library.get("material.water").getFloat("bands")).isEqualTo(5f);
        assertThat(library.get("material.water").cull()).isEqualTo(Material.Cull.FRONT);

        assertThatThrownBy(() -> library.preview("material.water", new JsonReader().parse(
                "{ \"version\": 1, \"shader\": \"ember.toon\", \"params\": { \"bnads\": 5 } }")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("bnads");
        assertThat(library.get("material.water").getFloat("bands")).as("a mistake changes nothing").isEqualTo(5f);

        assets.reload(List.of(assets.manifest().find("material.water")));
        assertThat(library.get("material.water").getFloat("bands")).as("over a hot reload").isEqualTo(5f);

        library.preview("material.water", null);
        assertThat(library.get("material.water").shader()).isEqualTo("shader.water");
    }

    /** Unsaved shaders of the editor's graphs (F3-119). */
    @Test
    void aShaderIsShownWithOtherGlslUntilItIsTakenBack() {
        com.badlogic.gdx.utils.JsonValue file = new JsonReader().parse("{ \"version\": 1, \"vertex\": "
                + "\"ember/standard.vert\", \"fragment\": \"glsl.water.frag\", \"features\": [\"lit\"], "
                + "\"params\": { \"mine\": { \"type\": \"float\", \"default\": 4 } } }");
        ShaderEntry before = library.entry("shader.water");
        Material made = library.create("shader.water");
        int stamp = library.stamp();
        assertThat(library.previewShader("shader.water", file, java.util.Map.of("glsl.water.frag",
                "void main() { /* mine */ }"))).isEmpty();
        assertThat(library.stamp()).isGreaterThan(stamp);
        assertThat(library.entry("shader.water").fragment.text).contains("/* mine */").contains("u_mine");
        assertThat(made.getFloat("mine")).as("materials get its parameters").isEqualTo(4f);

        assertThat(library.previewShader("shader.water", file, java.util.Map.of("glsl.water.frag",
                "\n#include \"glsl.none\""))).singleElement().asString().startsWith("glsl.water.frag:2:");
        assertThat(library.entry("shader.water").fragment.text).as("a mistake changes nothing").contains("mine");

        library.previewShader("shader.water", null, java.util.Map.of());
        assertThat(library.entry("shader.water").fragment.text).isEqualTo(before.fragment.text);
        library.destroy(made);
    }

    /** Pieces of a land come and go with materials of their own (F3-183). */
    @Test
    void aMaterialMadeInCodeIsForgottenWithItsModel() {
        assets.createMaterial("made.look", new JsonReader().parse("{ \"version\": 1, \"shader\": \"ember.toon\" }"));
        dev.ember3d.assets.MeshData mesh = new dev.ember3d.assets.MeshData(3, 3, false);
        mesh.indices[1] = 1;
        mesh.indices[2] = 2;
        assets.createModel("made.piece", mesh);
        Material water = library.get("material.water");
        assertThat(library.get("made.look").shader()).isEqualTo("ember.toon");
        assets.unload("made.piece");
        assets.unload("made.look");
        assertThatThrownBy(() -> library.get("made.look")).isInstanceOf(IllegalArgumentException.class);
        assertThat(library.get("material.water")).as("the files' stay").isSameAs(water);
    }

    @Test
    void theEditorsOwnMaterialsNeedNoAsset() {
        library.preview("editor.graph", new JsonReader().parse("{ \"version\": 1, \"shader\": \"ember.toon\" }"));
        assertThat(library.get("editor.graph").shader()).isEqualTo("ember.toon");
        library.preview("editor.graph", null);
        assertThatThrownBy(() -> library.get("editor.graph")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theShadersOfMaterialsAreTheEnginesAndTheGames() {
        assertThat(library.shaders()).contains("ember.pbr", "ember.toon", "shader.water").doesNotContain("ember.glow");
    }

    @Test
    void aMaterialIsCheckedAgainstItsShaderWithEveryProblemListed() {
        assertThatThrownBy(() -> library.get("material.typo")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid material 'material.typo':\n"
                        + "  shaders/typo.material.json: params.waveSped: shader 'shader.water' has no parameter "
                        + "'waveSped'; parameters: shallow, deep, waveSpeed, normals\n"
                        + "  shaders/typo.material.json: params.deep: expected a colour (\"#RRGGBB\", \"#RRGGBBAA\" or "
                        + "[r, g, b(, a)]), got 3");
        assertThatThrownBy(() -> library.get("material.wter")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("material.water");
        assertThatThrownBy(() -> library.shaderFile("shader.glass")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageEndingWith("; built-in shaders: ember.pbr, ember.toon, ember.unlit, ember.emissive, "
                        + "ember.water, ember.dissolve, ember.scroll, ember.rim, ember.hologram, ember.grass, "
                        + "ember.ground, ember.greybox, ember.terrain, ember.terrain_pbr, ember.surface, ember.surface_worn, "
                        + "ember.sight, ember.scope");
    }

    @Test
    void aGameShaderAssemblesWithEngineChunksAndItsOwnIncludes() {
        ShaderEntry water = library.entry("shader.water");

        assertThat(water.problem).isNull();
        assertThat(water.file.id()).isEqualTo("shader.water");
        assertThat(water.fragment.text).contains("uniform vec4 u_shallow;").contains("uniform sampler2D u_normals;")
                .contains("float ember_valueNoise(vec2 p)").contains("float waves(vec2 p)")
                .contains("vec3 ember_diffuseLight(vec3 n)");
        assertThat(water.vertex.text).contains("uniform float u_waveSpeed;").contains("mat4 ember_skinning()");
        BuiltInShadersTest.check("shader.water", water, water.vertex.text, true);
        BuiltInShadersTest.check("shader.water", water, water.fragment.text, false);
        assertThat(library.entry("shader.water")).as("cached").isSameAs(water);
    }

    @Test
    void theShaderReportListsDrawnShadersWithVariantsAndProblems() {
        library.entry("shader.water");
        library.entry("shader.cycle");
        library.postEntry("ember.fade");
        library.setVariantCounter(id -> id.equals("shader.water") ? 3 : 0);

        assertThat(library.shaderReport(new java.util.ArrayList<>())).containsExactly(
                "shader.cycle  0 variants  PROBLEM: glsl.b.glsl:1: include cycle: glsl.a.glsl -> glsl.b.glsl -> "
                        + "glsl.a.glsl",
                "shader.water  3 variants",
                "ember.fade  post effect");
    }

    @Test
    void anIncludeCycleIsKeptAsTheEntrysProblem() {
        assertThat(library.entry("shader.cycle").problem)
                .isEqualTo("glsl.b.glsl:1: include cycle: glsl.a.glsl -> glsl.b.glsl -> glsl.a.glsl");
    }

    @Test
    void aShaderWithoutTheTierIsDrawnWithItsFallback() {
        ShaderEntry low = library.entry("shader.semireal");
        ShaderEntry high = new MaterialLibrary(QualityTier.SEMIREALISTIC, false).entryFor(assets, "shader.semireal");

        assertThat(low.id).isEqualTo("shader.semireal");
        assertThat(low.file.id()).isEqualTo("ember.toon");
        assertThat(high.file.id()).isEqualTo("shader.semireal");
    }

    @Test
    void aHotReloadDropsTheCachesAndMovesCodeMadeMaterialsToTheNewShader() {
        Material water = library.get("material.water");
        ShaderEntry entry = library.entry("shader.water");
        Material mine = library.create("shader.water");
        int stamp = library.stamp();

        assets.reload(List.of(assets.manifest().find("shader.water"), assets.manifest().find("material.water")));

        assertThat(library.stamp()).isGreaterThan(stamp);
        assertThat(library.get("material.water")).isNotSameAs(water);
        assertThat(library.entry("shader.water")).isNotSameAs(entry);
        assertThat(mine.set("waveSpeed", 2f).getFloat("waveSpeed")).isEqualTo(2f);
        library.destroy(mine);
        assertThat(library.createdCount()).isZero();
    }
}
