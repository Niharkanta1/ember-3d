package dev.ember3d.demo.shaders;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.render.internal.MaterialLibrary;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

class ShadersDemoTest {

    @Test
    void configStartsTheModelSceneWithTheDemoComponents() {
        EngineConfig config = ShadersDemo.config(false);

        assertThat(config.firstScene).isNotNull();
        assertThat(config.firstScene.get()).isInstanceOf(ModelScene.class);
        assertThat(config.components).isInstanceOf(DemoComponents.class);
        config.validate();
    }

    @Test
    void theEffectsAreInTheManifestAndNameOnlyWhatIsThere() throws IOException {
        JsonValue manifest = new JsonReader().parse(Files.readString(Path.of("assets/manifest.json")));
        List<String> ids = new ArrayList<>();
        List<String> files = new ArrayList<>();
        for (JsonValue entry : manifest.get("assets")) {
            ids.add(entry.getString("id"));
            if ("effect".equals(entry.getString("type"))) {
                files.add(entry.getString("path"));
            }
        }
        assertThat(ids).contains(EffectsScene.EFFECTS);
        for (String file : files) {
            JsonValue effect = new JsonReader().parse(Files.readString(Path.of("assets", file)));
            assertThat(effect.getInt("version")).isEqualTo(2);
            for (JsonValue emitter : effect.get("emitters")) {
                if (emitter.has("model")) {
                    assertThat(ids).contains(emitter.getString("model"));
                }
            }
        }
        assertThat(Files.readString(Path.of("assets/input.json"))).contains("\"effects\": [\"E\"]");
    }

    @Test
    void everyModelTheSceneUsesIsAModelInTheManifest() throws IOException {
        JsonValue manifest = new JsonReader().parse(Files.readString(Path.of("assets/manifest.json")));
        List<String> models = new ArrayList<>();
        for (JsonValue entry : manifest.get("assets")) {
            if ("model".equals(entry.getString("type"))) {
                models.add(entry.getString("id"));
                assertThat(Path.of("assets", entry.getString("path"))).exists();
            }
        }

        assertThat(models).contains(ModelScene.PROPS).contains("model.column");
    }

    @Test
    void everyMaterialAndShaderTheSceneUsesIsInTheManifestWithItsFile() throws IOException {
        JsonValue manifest = new JsonReader().parse(Files.readString(Path.of("assets/manifest.json")));
        List<String> ids = new ArrayList<>();
        for (JsonValue entry : manifest.get("assets")) {
            ids.add(entry.getString("id"));
            assertThat(Path.of("assets", entry.getString("path"))).exists();
        }

        for (String material : ModelScene.RING_MATERIALS) {
            if (material != null) {
                assertThat(ids).contains(material);
            }
        }
        assertThat(ids).contains(GraphsScene.MATERIALS).contains(GraphsScene.EFFECTS);
        assertThat(ids).contains(ModelScene.COLUMN_MATERIAL, ModelScene.WATER_MATERIAL, "shader.water",
                "glsl.water.frag", "glsl.waves.glsl");
        assertThat(ShadersDemo.config(false).defaultShader).isEqualTo("ember.toon");
    }

    @Test
    void theDemosOwnPostEffectAndItsKeysAreInTheManifest() throws IOException {
        JsonValue manifest = new JsonReader().parse(Files.readString(Path.of("assets/manifest.json")));
        List<String> ids = new ArrayList<>();
        for (JsonValue entry : manifest.get("assets")) {
            ids.add(entry.getString("id"));
        }
        assertThat(ids).contains("shader.scanlines", "glsl.scanlines.frag", ShadersDemo.config(false).inputBindings);
        JsonValue post = new JsonReader().parse(Files.readString(Path.of("assets/shaders/scanlines.shader.json")));
        assertThat(post.get("features").asStringArray()).containsExactly("post");

        JsonValue actions = new JsonReader().parse(Files.readString(Path.of("assets/input.json")))
                .get("contexts").get("gameplay").get("actions");
        assertThat(PostShowcase.TOGGLES).allMatch(actions::has);
        assertThat(actions.has("next_preset")).isTrue();
        assertThat(java.util.Arrays.asList(PostShowcase.PRESETS)).allMatch(p -> p.length == PostShowcase.SHADERS.length);
        assertThat(java.util.Arrays.asList(PostShowcase.PRESETS)).as("the CRT scanlines only come on with key 6")
                .noneMatch(p -> p[5]);
        assertThat(post.get("params").get("flicker").getFloat("default")).as("no flicker unless asked").isZero();
    }

    @Test
    void theDemoShowsEveryBuiltInShaderAndPostEffectAndOneOfEachOfItsOwn() throws IOException {
        // F3-017: fails when the engine gains a built-in that the demo does not show
        JsonValue manifest = new JsonReader().parse(Files.readString(Path.of("assets/manifest.json")));
        List<String> materials = new ArrayList<>(List.of(ModelScene.COLUMN_MATERIAL, ModelScene.WATER_MATERIAL,
                ModelScene.SEA_MATERIAL));
        for (String material : ModelScene.RING_MATERIALS) {
            if (material != null) {
                materials.add(material);
            }
        }
        for (String[] effect : ModelScene.EFFECTS) {
            materials.add(effect[1]);
        }
        Set<String> shaders = new TreeSet<>();
        shaders.add(ShadersDemo.config(false).defaultShader);
        for (JsonValue entry : manifest.get("assets")) {
            if (materials.contains(entry.getString("id"))) {
                JsonValue material = new JsonReader().parse(Files.readString(Path.of("assets",
                        entry.getString("path"))));
                shaders.add(material.getString("shader"));
            }
        }

        // ember.grass draws only ModelInstances records (F3-080) and ember.ground is for ground (F3-083): both are
        // in demo-ground
        Set<String> shownHere = new TreeSet<>(MaterialLibrary.BUILT_IN);
        shownHere.remove("ember.grass");
        shownHere.remove("ember.ground");
        shownHere.remove("ember.greybox");       // of level shapes (F3-170), shown by demo-editor
        shownHere.remove("ember.terrain");       // for landscapes (F3-113), shown by demo-tiles
        shownHere.remove("ember.terrain_pbr");
        shownHere.remove("ember.surface");       // made of pictures (F3-160), shown by runSurfaceChecks
        shownHere.remove("ember.surface_worn");
        shownHere.remove("ember.sight");         // of weapons (F3-163), shown by demo-tps
        shownHere.remove("ember.scope");
        assertThat(shaders).containsAll(shownHere).contains("shader.water");
        Set<String> effectsHere = new TreeSet<>(MaterialLibrary.BUILT_IN_POST);
        effectsHere.remove("ember.focus");       // semirealistic only (F3-158), shown by runLensChecks
        effectsHere.remove("ember.motion");
        assertThat(PostShowcase.SHADERS).containsAll(effectsHere).contains("shader.scanlines");
        assertThat(PostShowcase.LABELS).hasSameSizeAs(PostShowcase.SHADERS);
    }

    @Test
    void theCaptionNamesThePresetsEffectsOrTheKeyedOnes() {
        assertThat(PostShowcase.caption(1, PostShowcase.PRESETS[1]))
                .isEqualTo("Preset 2/5: pixelate, vignette - tap or space for the next preset");
        assertThat(PostShowcase.caption(2, PostShowcase.PRESETS[2])).startsWith("Preset 3/5: no post effects");
        boolean[] keyed = new boolean[PostShowcase.SHADERS.length];
        keyed[5] = true;
        assertThat(PostShowcase.caption(-1, keyed)).startsWith("Keys: CRT scanlines -");
    }

    @Test
    void theProjectilesAreInstancedAndTheirMaterialAndScorchTextureAreInTheManifest() throws IOException {
        JsonValue manifest = new JsonReader().parse(Files.readString(Path.of("assets/manifest.json")));
        List<String> ids = new ArrayList<>();
        for (JsonValue entry : manifest.get("assets")) {
            ids.add(entry.getString("id"));
        }

        assertThat(ids).contains(Projectiles.MODEL, Projectiles.MATERIAL, Projectiles.SCORCH,
                Projectiles.IMPACT_SOUND, Projectiles.FIRE_SOUND);
        for (String wav : new String[] {"assets/sounds/impact.wav", "assets/sounds/fire.wav"}) {
            byte[] header = Files.readAllBytes(Path.of(wav));
            assertThat(header[22]).as("%s is mono, so it can be panned (F3-032)", wav).isEqualTo((byte) 1);
        }
        assertThat(Projectiles.COUNT).as("spike S3-07's projectile budget").isEqualTo(300);
        JsonValue actions = new JsonReader().parse(Files.readString(Path.of("assets/input.json")))
                .get("contexts").get("gameplay").get("actions");
        assertThat(actions.has("toggle_projectiles")).isTrue();
    }

    @Test
    void cameraKeysAreBoundAndPixelSnapFollowsPixelate() throws Exception {
        JsonValue actions = new JsonReader().parse(Files.readString(Path.of("assets/input.json")))
                .get("contexts").get("gameplay").get("actions");
        assertThat(actions.has("next_camera")).isTrue();
        assertThat(actions.has("shake")).isTrue();
        assertThat(PostShowcase.PRESETS[1][1]).as("preset 2 turns pixelate on").isTrue();
        assertThat(new PostShowcase().pixelSnap()).as("no chain yet: no snap").isZero();
    }

    @Test
    void theMonitorHasItsMaterialAndItsTextureIsLeftToTheView() throws Exception {
        JsonValue manifest = new JsonReader().parse(Files.readString(Path.of("assets/manifest.json")));
        List<String> ids = new ArrayList<>();
        for (JsonValue entry : manifest.get("assets")) {
            ids.add(entry.getString("id"));
        }
        assertThat(ids).contains(ViewShowcase.MATERIAL).doesNotContain(ViewShowcase.TEXTURE);
        JsonValue actions = new JsonReader().parse(Files.readString(Path.of("assets/input.json")))
                .get("contexts").get("gameplay").get("actions");
        assertThat(actions.has("next_view")).isTrue();
    }

    @Test
    void thePickKeyIsBound() throws Exception {
        JsonValue actions = new JsonReader().parse(Files.readString(Path.of("assets/input.json")))
                .get("contexts").get("gameplay").get("actions");
        assertThat(actions.get("pick_mode").asStringArray()).containsExactly("P");
    }
}
