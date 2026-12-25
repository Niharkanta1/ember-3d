package dev.ember3d.assets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.assets.loaders.FileHandleResolver;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.assets.AssetLoadException;
import dev.ember3d.assets.internal.ShaderFiles.MaterialFile;
import dev.ember3d.assets.internal.ShaderFiles.ParamType;
import dev.ember3d.assets.internal.ShaderFiles.ShaderFile;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Shader and material files (F3-011): parsing, every problem listed, manifest types and load-time checks. */
class ShaderFilesTest {

    private static final FileHandleResolver RESOLVER =
            path -> Gdx.files.internal(path.startsWith("assets-test/") ? path : "assets-test/" + path);

    @BeforeAll
    static void headlessLibgdx() {
        HeadlessGdx.install();
    }

    @AfterAll
    static void clearLibgdx() {
        HeadlessGdx.clear();
    }

    private static JsonValue file(String path) {
        return new JsonReader().parse(Gdx.files.internal("assets-test/" + path));
    }

    @Test
    void parsesAShaderFile() {
        List<String> problems = new ArrayList<>();

        ShaderFile water = ShaderFiles.shader("shader.water", file("shaders/water.shader.json"), "water", problems);

        assertThat(problems).isEmpty();
        assertThat(water.vertex()).isEqualTo("ember/standard.vert");
        assertThat(water.fragment()).isEqualTo("glsl.water.frag");
        assertThat(water.features()).containsExactly("lit", "fog");
        assertThat(water.tiers()).as("all tiers when not listed").containsExactlyInAnyOrder("LOW_POLY", "SEMIREALISTIC");
        assertThat(water.fallback()).isEqualTo("ember.unlit");
        assertThat(water.paramNames()).isEqualTo("shallow, deep, waveSpeed, normals");
        assertThat(water.param("shallow").type()).isEqualTo(ParamType.COLOR);
        assertThat(water.param("shallow").value()).containsExactly(0x5f / 255f, 0xd3 / 255f, 0xe8 / 255f, 1f);
        assertThat(water.param("waveSpeed").value()[0]).isEqualTo(0.6f);
        assertThat(water.param("normals").texture()).isNull();
        assertThat(water.param("nope")).isNull();
    }

    @Test
    void aPostEffectShaderStandsAloneAndCannotNameThePostUniforms() {
        List<String> problems = new ArrayList<>();
        ShaderFile post = ShaderFiles.shader("shader.scanlines", new JsonReader().parse("""
                { "version": 1, "vertex": "ember/post.vert", "fragment": "glsl.scanlines", "features": ["post"],
                  "params": { "lineCount": { "type": "float", "default": 240 } } }"""), "scanlines", problems);
        assertThat(problems).isEmpty();
        assertThat(post.isPost()).isTrue();

        ShaderFiles.shader("shader.bad", new JsonReader().parse("""
                { "version": 1, "vertex": "ember/post.vert", "fragment": "f", "features": ["post", "lit"],
                  "params": { "source": { "type": "float" }, "texelSize": { "type": "vec2" },
                              "blurStep": { "type": "vec2" } } }"""), "bad", problems);
        assertThat(problems).containsExactly(
                "bad: features: \"post\" (a post effect) cannot be combined with other features",
                "bad: params.source: u_source is an engine uniform; give the parameter another name",
                "bad: params.texelSize: u_texelSize is an engine uniform; give the parameter another name",
                "bad: params.blurStep: u_blurStep is an engine uniform; give the parameter another name");
    }

    @Test
    void listsEveryProblemOfAShaderFile() {
        List<String> problems = new ArrayList<>();

        ShaderFile bad = ShaderFiles.shader("shader.bad", file("shaders/bad.shader.json"), "bad.shader.json", problems);

        assertThat(bad).isNull();
        assertThat(problems).containsExactly(
                "bad.shader.json: unknown field \"colour\" (expected fallback, features, fragment, hdr, params, tiers, "
                        + "version, vertex)",
                "bad.shader.json: version 2 is not supported (expected 1)",
                "bad.shader.json: \"vertex\" must be an ID",
                "bad.shader.json: \"fragment\" must be an ID",
                "bad.shader.json: features: \"glowing\" is not one of fog, instanced, lit, post, sceneDepth, "
                        + "seeThrough, shadowed, skinned, tinted, transparent",
                "bad.shader.json: tiers: \"ULTRA\" is not one of LOW_POLY, SEMIREALISTIC",
                "bad.shader.json: tiers: list at least one tier",
                "bad.shader.json: params.a: type: must be one of float, vec2, vec3, vec4, color, int, bool, texture",
                "bad.shader.json: params.b.default: expected a number for a float, got \"x\"",
                "bad.shader.json: params.2c: a parameter name must be a GLSL name (letters, digits, _), not \"2c\"",
                "bad.shader.json: params.opacity: u_opacity is an engine uniform; give the parameter another name");
    }

    @Test
    void parsesAMaterialFileAndListsItsProblems() {
        List<String> problems = new ArrayList<>();
        MaterialFile water = ShaderFiles.material("material.water", file("shaders/water.material.json"), "w", problems);

        assertThat(problems).isEmpty();
        assertThat(water.shader()).isEqualTo("shader.water");
        assertThat(water.params()).containsOnlyKeys("waveSpeed", "deep");
        assertThat(water.blend()).isEqualTo("alpha");
        assertThat(water.cull()).isEqualTo("none");
        assertThat(water.depthTest()).isTrue();
        assertThat(water.depthWrite()).isFalse();
        assertThat(water.queue()).isEqualTo(2);
        assertThat(water.occlusion()).as("left out: on (F3-157)").isTrue();

        MaterialFile bad = ShaderFiles.material("m", new JsonReader().parse("""
                { "blend": "glass", "cull": 1, "depthTest": "yes", "queue": 1.5, "params": { "a": { } }, "x": 0 }
                """), "m.material.json", problems);

        assertThat(bad).isNull();
        assertThat(problems).containsExactly(
                "m.material.json: unknown field \"x\" (expected blend, cull, depthTest, depthWrite, occlusion, params, "
                        + "queue, shader, version)",
                "m.material.json: \"version\" must be 1",
                "m.material.json: \"shader\" must be an ID",
                "m.material.json: params.a: must be a number, true/false, a colour \"#RRGGBB[AA]\", a list of 2-4 "
                        + "numbers or a texture ID",
                "m.material.json: blend: must be one of additive, alpha, multiply, opaque",
                "m.material.json: cull: must be one of back, front, none",
                "m.material.json: depthTest: must be true or false",
                "m.material.json: queue: must be a whole number");
    }

    @Test
    void readsValuesOfEveryParameterType() {
        float[] v = new float[4];
        JsonReader json = new JsonReader();

        assertThat(ShaderFiles.value(ParamType.FLOAT, json.parse("[2.5]").child, v)).isNull();
        assertThat(v).containsExactly(2.5f, 0f, 0f, 0f);
        assertThat(ShaderFiles.value(ParamType.VEC3, json.parse("[[1, 2, 3]]").child, v)).isNull();
        assertThat(v).containsExactly(1f, 2f, 3f, 0f);
        assertThat(ShaderFiles.value(ParamType.COLOR, json.parse("[\"#ff000080\"]").child, v)).isNull();
        assertThat(v).containsExactly(1f, 0f, 0f, 128 / 255f);
        assertThat(ShaderFiles.value(ParamType.COLOR, json.parse("[[0.5, 0.25, 1]]").child, v)).isNull();
        assertThat(v).as("alpha 1 when not given").containsExactly(0.5f, 0.25f, 1f, 1f);
        assertThat(ShaderFiles.value(ParamType.INT, json.parse("[3]").child, v)).isNull();
        assertThat(ShaderFiles.value(ParamType.BOOL, json.parse("[true]").child, v)).isNull();
        assertThat(v[0]).isEqualTo(1f);
        assertThat(ShaderFiles.value(ParamType.TEXTURE, json.parse("[\"tex.a\"]").child, v)).isNull();

        assertThat(ShaderFiles.value(ParamType.INT, json.parse("[1.5]").child, v))
                .isEqualTo("expected a whole number for an int, got 1.5");
        assertThat(ShaderFiles.value(ParamType.VEC2, json.parse("[[1, 2, 3]]").child, v))
                .isEqualTo("expected a list of 2 numbers for a vec2, got a list of 3");
        assertThat(ShaderFiles.value(ParamType.COLOR, json.parse("[\"red\"]").child, v))
                .isEqualTo("\"red\" is not a colour (expected \"#RRGGBB\" or \"#RRGGBBAA\")");
        assertThat(ShaderFiles.value(ParamType.TEXTURE, json.parse("[3]").child, v))
                .isEqualTo("expected a texture asset ID, got 3");
    }

    @Test
    void manifestTypesNeedTheirFileExtensions() {
        AssetLoadException e = org.assertj.core.api.Assertions.catchThrowableOfType(AssetLoadException.class,
                () -> AssetManifest.parse("""
                        { "version": 1, "assets": [
                          { "id": "glsl.a", "path": "a.txt", "type": "glsl", "group": "g" },
                          { "id": "shader.a", "path": "a.json", "type": "shader", "group": "g" },
                          { "id": "material.a", "path": "a.json", "type": "material", "group": "g" },
                          { "id": "glsl.ok", "path": "ok.frag", "type": "glsl", "group": "g" },
                          { "id": "shader.ok", "path": "ok.shader.json", "type": "shader", "group": "g" },
                          { "id": "material.ok", "path": "ok.material.json", "type": "material", "group": "g" }
                        ] }
                        """, "m"));

        assertThat(e.problems()).containsExactly(
                "assets[0] (\"glsl.a\"): a glsl file must be a .glsl, .vert or .frag file (was a.txt)",
                "assets[1] (\"shader.a\"): a shader must be a .shader.json file (was a.json)",
                "assets[2] (\"material.a\"): a material must be a .material.json file (was a.json)");
    }

    @Test
    void anInvalidShaderFileFailsItsGroupWithEveryProblem() {
        GdxAssets assets = new GdxAssets(AssetManifest.parse("""
                { "version": 1, "assets": [
                  { "id": "shader.bad", "path": "shaders/bad.shader.json", "type": "shader", "group": "bad" },
                  { "id": "shader.water", "path": "shaders/water.shader.json", "type": "shader", "group": "ok" },
                  { "id": "glsl.water.frag", "path": "shaders/water.frag", "type": "glsl", "group": "ok" }
                ] }
                """, "m"), RESOLVER);
        try {
            assets.loadGroup("ok").finish();
            assertThat(assets.get("shader.water", JsonValue.class).getString("fragment")).isEqualTo("glsl.water.frag");
            assertThat(assets.get("glsl.water.frag", String.class)).contains("ember_writeColor");

            Throwable t = org.assertj.core.api.Assertions.catchThrowable(() -> assets.loadGroup("bad").finish());

            assertThat(t).isNotNull();
            String all = messages(t);
            assertThat(all).contains("Invalid shader file").contains("version 2 is not supported (expected 1)")
                    .contains("params.2c: a parameter name must be a GLSL name");
        } finally {
            assets.dispose();
        }
    }

    private static String messages(Throwable t) {
        StringBuilder b = new StringBuilder();
        for (Throwable c = t; c != null; c = c.getCause()) {
            b.append(c.getMessage()).append('\n');
        }
        return b.toString();
    }
}
