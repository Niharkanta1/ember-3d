package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.assets.internal.ShaderFiles;
import dev.ember3d.assets.internal.ShaderFiles.Param;
import dev.ember3d.render.QualityTier;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * GLSL portability of the built-in shaders, headless (F3-011, TEST_PLAN "Every shader"): each assembles for both
 * stages, keeps GLSL ES 3.00 reserved words out, balances its conditionals and declares each parameter once. Compiling
 * needs a GPU: the demo does that on desktop and the phone.
 */
class BuiltInShadersTest {

    /** GLSL ES 3.00 keywords reserved for future use (section 3.7), minus attribute and varying, which the engine
     * header turns into in/out with macros. A name from this list compiles on desktop drivers and fails on phones. */
    static final Set<String> RESERVED = Set.of("coherent", "volatile", "restrict", "readonly", "writeonly",
            "resource", "atomic_uint", "noperspective", "patch", "sample", "subroutine", "common", "partition",
            "active", "asm", "class", "union", "enum", "typedef", "template", "this", "goto", "inline", "noinline",
            "public", "static", "extern", "external", "interface", "long", "short", "double", "half", "fixed",
            "unsigned", "superp", "input", "output", "hvec2", "hvec3", "hvec4", "dvec2", "dvec3", "dvec4", "fvec2",
            "fvec3", "fvec4", "sampler3DRect", "filter", "image1D", "image2D", "image3D", "imageCube", "iimage1D",
            "iimage2D", "iimage3D", "iimageCube", "uimage1D", "uimage2D", "uimage3D", "uimageCube", "image1DArray",
            "image2DArray", "iimage1DArray", "iimage2DArray", "uimage1DArray", "uimage2DArray", "imageBuffer",
            "iimageBuffer", "uimageBuffer", "sampler1D", "sampler1DShadow", "sampler1DArray", "sampler1DArrayShadow",
            "isampler1D", "isampler1DArray", "usampler1D", "usampler1DArray", "sampler2DRect", "sampler2DRectShadow",
            "isampler2DRect", "usampler2DRect", "samplerBuffer", "isamplerBuffer", "usamplerBuffer", "sampler2DMS",
            "isampler2DMS", "usampler2DMS", "sampler2DMSArray", "isampler2DMSArray", "usampler2DMSArray", "sizeof",
            "cast", "namespace", "using");

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private final MaterialLibrary library = new MaterialLibrary(QualityTier.LOW_POLY, false);
    private final MaterialLibrary semirealistic = new MaterialLibrary(QualityTier.SEMIREALISTIC, false);

    /** An effect as the low-poly tier has it, or as the only tier that has it does (F3-158). */
    private ShaderEntry post(String id) {
        ShaderEntry entry = library.postEntry(id);
        return entry != null ? entry : semirealistic.postEntry(id);
    }

    @TestFactory
    Stream<DynamicTest> everyBuiltInShaderIsPortableGlsl() {
        List<String> ids = new ArrayList<>(MaterialLibrary.BUILT_IN);
        ids.add(MaterialLibrary.ERROR_SHADER);
        ids.add(MaterialLibrary.OUTLINE_SHADER);
        ids.add(MaterialLibrary.LIGHT_CONE_SHADER);
        return ids.stream().map(id -> DynamicTest.dynamicTest(id, () -> {
            ShaderEntry entry = library.entry(id);
            assertThat(entry.problem).as(id + " assembles").isNull();
            check(id, entry, entry.vertex.text, true);
            check(id, entry, entry.fragment.text, false);
        }));
    }

    @TestFactory
    Stream<DynamicTest> everyBuiltInPostEffectAndInternalStepIsPortableGlsl() {
        Stream<DynamicTest> effects = MaterialLibrary.BUILT_IN_POST.stream().map(id -> DynamicTest.dynamicTest(id,
                () -> {
                    ShaderEntry entry = post(id);
                    assertThat(entry.problem).as(id + " assembles").isNull();
                    assertThat(entry.file.isPost()).isTrue();
                    check(id, entry, entry.vertex.text, true);
                    check(id, entry, entry.fragment.text, false);
                    assertThat(entry.fragment.text).contains("uniform sampler2D u_source;");
                }));
        Stream<DynamicTest> steps = Stream.of("ember/glow_bright.frag", "ember/blur.frag", "ember/post_error.frag")
                .map(step -> DynamicTest.dynamicTest(step, () -> {
                    ShaderEntry glow = library.postEntry("ember.glow");
                    GlslAssembler.Result fs = GlslAssembler.assemble(GlslAssembler.header(false,
                            glow.file.params(), true), step, library::glsl);
                    check(step, glow, fs.text, false);
                }));
        Stream<DynamicTest> focus = Stream.of("ember/focus_half.frag", "ember/focus_spread.frag")
                .map(step -> DynamicTest.dynamicTest(step, () -> {
                    ShaderEntry entry = post("ember.focus");
                    check(step, entry, GlslAssembler.assemble(GlslAssembler.header(false, entry.file.params(), true),
                            step, semirealistic::glsl).text, false);
                }));
        return Stream.concat(Stream.concat(effects, steps), focus);
    }

    @Test
    void noMacroHasEmptyBrackets() throws IOException {
        // The Adreno compiler of the reference phone refuses them, desktop drivers do not (F3-167).
        Pattern empty = Pattern.compile("^\\s*#\\s*define\\s+\\w+\\(\\s*\\)", Pattern.MULTILINE);
        try (Stream<Path> files = Files.list(Path.of("src/main/resources/ember/shaders"))) {
            for (Path file : files.toList()) {
                assertThat(empty.matcher(Files.readString(file)).find()).as(file.toString()).isFalse();
            }
        }
    }

    @TestFactory
    Stream<DynamicTest> everyFragmentInputIsAnOutputOfTheVertexStage() {
        // GLSL ES refuses to link a fragment input that the vertex stage does not declare; desktop drivers allow it.
        List<String> ids = new ArrayList<>(MaterialLibrary.BUILT_IN);
        ids.add(MaterialLibrary.ERROR_SHADER);
        ids.add(MaterialLibrary.OUTLINE_SHADER);
        ids.add(MaterialLibrary.LIGHT_CONE_SHADER);
        Pattern varying = Pattern.compile("^\\s*varying\\s+(?:\\w+\\s+)?\\w+\\s+(v_\\w+)\\s*;", Pattern.MULTILINE);
        Stream<DynamicTest> models = ids.stream().map(id -> DynamicTest.dynamicTest(id, () -> {
            ShaderEntry entry = library.entry(id);
            assertInputsDeclared(id, entry.vertex.text, entry.fragment.text, varying);
        }));
        Stream<DynamicTest> post = MaterialLibrary.BUILT_IN_POST.stream().map(id -> DynamicTest.dynamicTest(id, () -> {
            ShaderEntry entry = post(id);
            assertInputsDeclared(id, entry.vertex.text, entry.fragment.text, varying);
        }));
        return Stream.concat(models, post);
    }

    private static void assertInputsDeclared(String id, String vertex, String fragment, Pattern varying) {
        Set<String> outputs = new TreeSet<>();
        Matcher v = varying.matcher(vertex);
        while (v.find()) {
            outputs.add(v.group(1));
        }
        Matcher f = varying.matcher(fragment);
        Set<String> inputs = new TreeSet<>();
        while (f.find()) {
            inputs.add(f.group(1));
        }
        assertThat(outputs).as(id + ": the vertex stage declares every fragment input").containsAll(inputs);
    }

    @Test
    void theSkysStagesArePortableForEveryNumberOfPictures() {
        String vs = SkyDraw.source(true, library::glsl);
        String fs = SkyDraw.source(false, library::glsl);
        for (String stage : List.of(vs, fs)) {
            assertThat(stage).doesNotContain("#include").doesNotContain("\r");
            assertThat(count(stage, "^\\s*#\\s*endif", true)).isEqualTo(count(stage, "^\\s*#\\s*if", true));
        }
        assertThat(vs).contains("varying vec3 v_direction;");
        assertThat(fs).contains("varying vec3 v_direction;").contains("vec3 ember_skyGradient(vec3 dir)");
        assertThat(SkyDraw.prefix(2)).contains("#define GAMMA_CORRECTION 2.2\n#define EMBER_SKY_PICTURES 2\n");
        for (String id : List.of("ember.pbr", "ember.toon", "ember.water")) {
            assertThat(library.entry(id).fragment.text).as(id).contains("EMBER_AMBIENT(n)")
                    .contains("uniform vec3 u_ambientBelow;");
        }
    }

    @Test
    void fogAndShadowExtrasAreVariantsAndWithoutThemNothingIsDefined() {
        assertThat(ExtrasAttribute.defines(0)).isEmpty();
        assertThat(ExtrasAttribute.defines(ExtrasAttribute.LOW_FOG | ExtrasAttribute.FOG_SKY
                | ExtrasAttribute.FOG_PICTURES | ExtrasAttribute.SHADOW_FADE | 2 * ExtrasAttribute.SOFTNESS))
                .isEqualTo("#define emberLowFogFlag\n#define emberFogSkyFlag\n#define EMBER_SKY_PICTURES 2\n"
                        + "#define emberShadowFadeFlag\n#define EMBER_SHADOW_SOFTNESS 2\n");
        assertThat(ExtrasAttribute.defines(ExtrasAttribute.GROUND_SHADE)).isEqualTo("#define emberGroundShadeFlag\n");
        for (String id : List.of("ember.pbr", "ember.toon", "ember.water")) {
            String text = library.entry(id).fragment.text;
            assertThat(text).as(id).contains("#ifdef emberGroundShadeFlag").contains("#ifdef emberLowFogFlag").contains("vec3 ember_skyGradient(vec3 dir)");
        }
        assertThat(library.entry("ember.toon").fragment.text).contains("#define EMBER_SHADOW_STEPPED");
    }

    @Test
    void sceneDepthShadersGetTheDepthAndEveryMaterialStageGetsTheModelFlash() {
        ShaderEntry water = library.entry("ember.water");
        assertThat(water.file.readsSceneDepth()).isTrue();
        assertThat(water.fragment.text).contains("#define EMBER_SCENE_DEPTH\nuniform sampler2D u_sceneDepth;\n")
                .contains("float ember_thickness()");
        assertThat(water.vertex.text).as("fragment stage only").doesNotContain("u_sceneDepth");

        ShaderEntry pbr = library.entry("ember.pbr");
        assertThat(pbr.file.readsSceneDepth()).isFalse();
        assertThat(pbr.fragment.text).contains("uniform vec4 u_modelFlash;")
                .contains("color = mix(color, u_modelFlash.rgb, u_modelFlash.a);").doesNotContain("u_sceneDepth");
        assertThat(library.postEntry("ember.glow").fragment.text).as("post stages have no model")
                .doesNotContain("u_modelFlash");
        assertThat(ShaderFiles.ENGINE_UNIFORMS).contains("modelFlash", "sceneDepth");
    }

    @Test
    void theToonShaderFeedsItsParametersThroughTheShadingHooks() {
        ShaderEntry toon = library.entry("ember.toon");
        String fs = toon.fragment.text;
        assertThat(fs).contains("#define EMBER_DIFFUSE_TERM(NdotL) ember_toonBands((NdotL), u_bands, u_bandSoftness)")
                .contains("vec3 factor = color * EMBER_DIFFUSE_TERM(NdotL);")
                .contains("float shadows = EMBER_SHADOW_FADE(EMBER_SHADOW_TERM(getShadow()));")
                .contains("color += ember_rim(n, v, u_rimColor.rgb, u_rimWidth, u_rimStrength);");
        assertThat(fs.indexOf("float ember_toonBands")).as("defined before the light chunk uses it")
                .isLessThan(fs.indexOf("vec3 factor = color * EMBER_DIFFUSE_TERM(NdotL);"));
        assertThat(library.entry("ember.pbr").fragment.text).as("PBR keeps gdx-gltf's terms")
                .contains("#define EMBER_DIFFUSE_TERM(NdotL) (NdotL)").doesNotContain("ember_toonBands");
    }

    @Test
    void parameterNamesCannotShadowAnyUniformOfTheEngineChunks() throws IOException {
        Pattern uniform = Pattern.compile("^\\s*uniform\\s+\\w+\\s+(?:\\w+\\s+)?u_(\\w+)", Pattern.MULTILINE);
        Set<String> declared = new TreeSet<>();
        List<String> texts = new ArrayList<>();
        texts.add(GlslAssembler.header(true, List.of()));
        texts.add(GlslAssembler.header(false, List.of(), true));
        try (Stream<Path> files = Files.list(Path.of("src/main/resources/ember/shaders"))) {
            for (Path f : (Iterable<Path>) files::iterator) {
                texts.add(Files.readString(f));
            }
        }
        for (String text : texts) {
            Matcher m = uniform.matcher(text);
            while (m.find()) {
                declared.add(m.group(1));
            }
        }

        assertThat(declared).isNotEmpty();
        assertThat(ShaderFiles.ENGINE_UNIFORMS).containsAll(declared);
    }

    /** Checks one assembled stage as the GPU would get it on both platforms. */
    static void check(String id, ShaderEntry entry, String text, boolean vertex) {
        String stage = id + (vertex ? " vertex" : " fragment");
        for (String version : List.of(Glsl.DESKTOP, Glsl.ANDROID)) {
            String program = version + "#define numBones 4\n" + text;
            assertThat(program).as(stage).doesNotContain("#include").doesNotContain("\r");
            assertThat(count(program, "^\\s*#version", true)).as(stage + ": one version line").isEqualTo(1);
        }
        int ifs = count(text, "^\\s*#\\s*if", true);
        int endifs = count(text, "^\\s*#\\s*endif", true);
        assertThat(endifs).as(stage + ": #if and #endif balance").isEqualTo(ifs);
        String code = stripCommentsAndDirectives(text);
        Matcher m = IDENTIFIER.matcher(code);
        List<String> reserved = new ArrayList<>();
        while (m.find()) {
            if (RESERVED.contains(m.group())) {
                reserved.add(m.group());
            }
        }
        assertThat(reserved).as(stage + ": GLSL ES reserved words").isEmpty();
        for (Param p : entry.file.params()) {
            assertThat(count(text, "^uniform \\w+ u_" + p.name() + ";", true)).as(stage + " declares u_" + p.name())
                    .isEqualTo(1);
        }
        assertThat(count(text, "^out vec4 out_FragColor;", true)).isEqualTo(vertex ? 0 : 1);
    }

    static int count(String text, String regex, boolean multiline) {
        Matcher m = Pattern.compile(regex, multiline ? Pattern.MULTILINE : 0).matcher(text);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }

    static String stripCommentsAndDirectives(String text) {
        String noBlock = text.replaceAll("(?s)/\\*.*?\\*/", " ");
        StringBuilder b = new StringBuilder();
        for (String line : noBlock.split("\n")) {
            int c = line.indexOf("//");
            String code = c >= 0 ? line.substring(0, c) : line;
            if (!code.trim().startsWith("#")) {
                b.append(code).append('\n');
            }
        }
        return b.toString();
    }
}
