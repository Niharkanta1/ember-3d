package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.g3d.attributes.BlendingAttribute;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.assets.internal.ShaderFiles;
import dev.ember3d.core.LogConfig;
import dev.ember3d.core.LogSink;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.MaterialParams;
import dev.ember3d.render.Model;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.SeeThroughWindow;
import dev.ember3d.render.SeeThroughWindow.Style;
import java.util.ArrayList;
import java.util.List;
import net.mgsx.gltf.scene3d.scene.SceneAsset;
import net.mgsx.gltf.scene3d.shaders.PBRShaderConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Which materials the see-through window opens, and what the shaders get (F3-081). Headless: nothing is compiled. */
class SeeThroughShaderTest {

    final MaterialLibrary library = new MaterialLibrary(QualityTier.SEMIREALISTIC, true);
    final SeeThroughWindow window = new SeeThroughWindow(() -> true);
    final FrameUniforms frame = new FrameUniforms();
    final PerspectiveCamera camera = new PerspectiveCamera(60f, 800f, 600f);
    final World world = new World(false);
    GdxAssets assets;

    @BeforeEach
    void set() {
        HeadlessGdx.install();
        camera.near = 0.1f;
        camera.far = 100f;
        camera.position.set(0f, 0f, 10f);
        camera.lookAt(0f, 0f, 0f);
        camera.update();
        assets = new GdxAssets(AssetManifest.parse(MaterialLibraryTest.MANIFEST, "test manifest"),
                MaterialLibraryTest.RESOLVER);
        assets.loadGroup("s").finish();
    }

    @AfterEach
    void clear() {
        assets.dispose();
        HeadlessGdx.clear();
        LogConfig.resetToDefaults();
    }

    @Test
    void theModelShadersListTheFeatureAndBringItsParameterTurnedOff() {
        for (String id : List.of("ember.toon", "ember.pbr", "ember.unlit", "ember.outline")) {
            ShaderEntry e = library.entry(id);
            assertThat(e.problem).as(id).isNull();
            assertThat(e.seesThrough).as(id).isTrue();
            assertThat(e.file.param("seeThrough").value()[0]).as(id).isZero();
            assertThat(e.fragment.text).as(id).contains("#ifdef emberSeeThroughFlag\nuniform vec4 u_emberWindow;")
                    .contains("seeThroughAlpha();");
        }
        for (String id : List.of("ember.grass", "ember.water")) {
            assertThat(library.entry(id).seesThrough).as(id).isFalse();
        }
    }

    @Test
    void aShaderMayDeclareTheParameterItselfButOnlyAsAFloat() {
        List<String> problems = new ArrayList<>();
        String file = "{ \"version\": 1, \"vertex\": \"v\", \"fragment\": \"f\", \"features\": [\"seeThrough\"],"
                + " \"params\": { \"seeThrough\": { \"type\": \"%s\", \"default\": %s } } }";

        ShaderFiles.ShaderFile on = ShaderFiles.shader("s", new JsonReader().parse(file.formatted("float", "1")), "w",
                problems);
        assertThat(problems).isEmpty();
        assertThat(on.params()).hasSize(1);
        assertThat(on.param("seeThrough").value()[0]).isEqualTo(1f);

        assertThat(ShaderFiles.shader("s", new JsonReader().parse(file.formatted("bool", "true")), "w", problems))
                .isNull();
        assertThat(problems).containsExactly("w: params.seeThrough: the feature \"seeThrough\" needs it to be a float");
    }

    @Test
    void onlyMaterialsThatTurnItOnGetTheVariantAndOnlyWhileTheWindowIsOn() {
        EmberShaderProvider provider = new EmberShaderProvider(new PBRShaderConfig(), library, frame);
        EmberMaterialAttribute part = new EmberMaterialAttribute();
        part.entry = library.entry("ember.toon");
        part.material = library.create("ember.toon");
        Renderable r = new Renderable();
        r.material = new com.badlogic.gdx.graphics.g3d.Material(part);
        window.setEnabled(true);
        frame.window.prepare(window, camera, library);

        assertThat(provider.seeThrough(r)).as("not turned on").isFalse();
        part.material.set("seeThrough", 1f);
        assertThat(provider.seeThrough(r)).isTrue();
        MaterialParams closed = new MaterialParams();
        closed.set("seeThrough", 0f);
        part.overrides = closed;
        assertThat(provider.seeThrough(r)).as("the entity's value goes first").isFalse();
        part.overrides = null;
        part.entry = library.entry("ember.grass");
        assertThat(provider.seeThrough(r)).as("a shader without the feature").isFalse();
        part.entry = library.entry("ember.toon");
        window.setEnabled(false);
        frame.window.prepare(window, camera, library);
        assertThat(provider.seeThrough(r)).as("the window is off").isFalse();
    }

    @Test
    void solidPartsOfTheEnginesShadersAreSplitAndTheirOwnShaderNeverDiscards() {
        EmberShaderProvider provider = new EmberShaderProvider(new PBRShaderConfig(), library, frame);
        EmberMaterialAttribute part = new EmberMaterialAttribute();
        part.entry = library.entry("ember.toon");
        part.material = library.create("ember.toon");
        part.material.set("seeThrough", 1f);
        Renderable r = new Renderable();
        r.material = new com.badlogic.gdx.graphics.g3d.Material(part);

        assertThat(provider.window(r)).as("the window is off").isEqualTo(EmberShaderProvider.WINDOW_NONE);
        frame.window.prepare(window.setEnabled(true), camera, library);
        assertThat(provider.window(r)).isEqualTo(EmberShaderProvider.WINDOW_SPLIT);
        part.material.setDepthWrite(false);
        assertThat(provider.window(r)).as("no depth to compare with").isEqualTo(EmberShaderProvider.WINDOW_DIRECT);
        part.material.setDepthWrite(true);
        r.material.set(new BlendingAttribute(true, 1f));
        assertThat(provider.window(r)).as("blended").isEqualTo(EmberShaderProvider.WINDOW_DIRECT);

        assertThat(library.windowDepthFragment().text).contains("seeThroughAlpha();", "discard;")
                .doesNotContain("ember_writeColor");
        assertThat(library.entry("ember.toon").vertex.text)
                .contains("#ifdef emberWindowSplitFlag").contains("invariant gl_Position;");
    }

    @Test
    void theFocusArrivesAsAPlaceOnTheScreenAndADistance() {
        WindowFrame w = frame.window;
        w.prepare(window.setEnabled(true), camera, library);
        assertThat(w.active).isTrue();
        assertThat(w.places[3]).as("no focus yet: nothing opens").isZero();

        w.prepare(window.setFocus(0f, 0f, 0f), camera, library);
        assertThat(w.places[0]).isCloseTo(0.5f, within(1e-5f));
        assertThat(w.places[1]).isCloseTo(0.5f, within(1e-5f));
        assertThat(w.places[2]).isEqualTo(0.12f);
        assertThat(w.places[3]).isCloseTo(10f * WindowFrame.NEARER, within(1e-4f));

        // 60 degrees high: at 10 m the top of the screen is 5.77 m up
        w.prepare(window.setFocus(0f, 10f * (float) Math.tan(Math.toRadians(30)), 0f), camera, library);
        assertThat(w.places[1]).isCloseTo(1f, within(1e-4f));

        w.prepare(window.setFocus(0f, 0f, 20f), camera, library);
        assertThat(w.places[3]).as("behind the camera: nothing opens").isZero();
    }

    @Test
    void aSmoothWindowBlendsOpaqueMaterialsThatTakePartAndGivesThemBack() {
        WorldPass pass = new WorldPass(library, new EnvironmentStage(new dev.ember3d.render.Lighting(),
                com.badlogic.gdx.graphics.Color.BLACK, () -> null, () -> true));
        pass.setSeeThrough(window.setEnabled(true).setStyle(Style.SMOOTH));
        pass.bind(world, assets);
        Model model = new Model("model.crate");
        model.material = "material.painted";
        int entity = world.create();
        world.add(entity, new Transform());
        world.add(entity, model);
        library.get("material.painted").setBlend(dev.ember3d.render.Material.Blend.OPAQUE);
        WorldPass.Drawn d = new WorldPass.Drawn(assets.get("model.crate", SceneAsset.class));
        MaterialParams on = new MaterialParams();
        on.set("seeThrough", 1f);

        pass.prepareWindow(camera);
        pass.parts(entity, d, model, library.stamp());
        assertThat(d.partMaterials.first().has(BlendingAttribute.Type)).as("not taking part").isFalse();

        d.parts.first().entry = library.entry("ember.toon");
        world.add(entity, on);
        pass.parts(entity, d, model, library.stamp());
        assertThat(d.partMaterials.first().has(BlendingAttribute.Type)).isTrue();

        window.setStyle(Style.DITHERED);
        pass.prepareWindow(camera);
        pass.parts(entity, d, model, library.stamp());
        assertThat(d.partMaterials.first().has(BlendingAttribute.Type)).as("dithered needs no blending").isFalse();
    }

    @Test
    void aMaskThatIsNoLoadedTextureIsLoggedOnceAndTheSoftOneUsed() {
        List<String> errors = new ArrayList<>();
        LogSink sink = (level, tag, message, error) -> {
            if (level == dev.ember3d.core.LogLevel.ERROR) {
                errors.add(message);
            }
        };
        LogConfig.addSink(sink);
        com.badlogic.gdx.Gdx.gl = HeadlessGdx.stub(com.badlogic.gdx.graphics.GL20.class);
        com.badlogic.gdx.Gdx.gl20 = com.badlogic.gdx.Gdx.gl;
        library.bind(assets);

        assertThat(library.mask("texture.none", SeeThroughWindow.SOFT_MASK)).isNotNull()
                .isSameAs(library.mask("texture.none", SeeThroughWindow.SOFT_MASK))
                .isSameAs(library.mask(SeeThroughWindow.SOFT_MASK, SeeThroughWindow.SOFT_MASK));
        assertThat(library.mask("model.crate", SeeThroughWindow.SOFT_MASK)).isNotNull();

        assertThat(errors).hasSize(2);
        assertThat(errors.get(0)).contains("'texture.none' is not in the manifest", "'ember.window-soft' is used",
                "ember.window-leafy");
        assertThat(errors.get(1)).contains("'model.crate' is a model, not a texture");
        library.dispose();
    }
}
