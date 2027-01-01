package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.g3d.Shader;
import com.badlogic.gdx.graphics.g3d.attributes.BlendingAttribute;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.utils.ObjectSet;
import dev.ember3d.core.Log;
import java.util.Locale;
import net.mgsx.gltf.scene3d.shaders.PBRShader;
import net.mgsx.gltf.scene3d.shaders.PBRShaderConfig;
import net.mgsx.gltf.scene3d.shaders.PBRShaderProvider;

/**
 * Compiles Ember3D shaders per variant (F3-011). gdx-gltf builds the variant's defines from the renderable
 * (skinning, bones, lights, shadows, fog, textures, vertex colours) and caches the compiled shaders; this provider
 * supplies the GLSL of the shader the part's {@link EmberMaterialAttribute} names. A variant that fails to compile is
 * logged with file and line, and drawn with the error shader in dev runs or the shader's fallback in release builds.
 */
class EmberShaderProvider extends PBRShaderProvider {

    private static final Log LOG = Log.get("render");
    /** The define of instanced variants (F3-018, {@code ember/instancing.glsl}). */
    static final String INSTANCED_FLAG = "instancedFlag";

    final MaterialLibrary library;
    final FrameUniforms frame;
    private final PBRShaderConfig base;
    private final ObjectSet<String> failed = new ObjectSet<>();
    /** Not opened by the see-through window (F3-081). */
    static final int WINDOW_NONE = 0;
    /** Opened by its own shader, which discards: blended materials and games' shaders. */
    static final int WINDOW_DIRECT = 1;
    /** Its depth is written first by a small shader that discards; its own shader draws where the depth is equal. */
    static final int WINDOW_SPLIT = 2;
    private static final String TEXTURED = "#define textureFlag\n";
    private static final java.util.Set<String> SPLIT = java.util.Set.of("ember.toon", "ember.pbr", "ember.unlit",
            "ember.surface", "ember.surface_worn",
            "ember.sight", "ember.scope");
    /** Looking for or compiling the depth shader of {@link #WINDOW_SPLIT}. */
    boolean depthPass;
    private Texture white;
    private int compiled;

    EmberShaderProvider(PBRShaderConfig config, MaterialLibrary library, FrameUniforms frame) {
        super(config);
        this.base = config;
        this.library = library;
        this.frame = frame;
    }

    /** gdx-gltf's defines, plus {@code instancedFlag} for an instanced mesh (F3-018). */
    @Override
    public String createPrefixBase(Renderable renderable, PBRShaderConfig config) {
        String prefix = super.createPrefixBase(renderable, config);
        if (renderable.environment != null && renderable.environment.has(AmbientBelowAttribute.TYPE)) {
            prefix += "#define ambientBelowFlag\n";   // F3-072
        }
        prefix += library.hdr() ? MaterialLibrary.HDR_DEFINE : "";   // F3-153
        prefix += library.toneInSurface() ? MaterialLibrary.TONE_DEFINE : "";   // F3-167
        prefix += ExtrasAttribute.defines(extras(renderable));
        int window = window(renderable);   // F3-081
        if (window == WINDOW_DIRECT || depthPass) {
            prefix += "#define emberSeeThroughFlag\n";
            prefix += frame.window.several ? "#define emberWindowsFlag\n" : "";   // F3-181
        }
        if (window == WINDOW_SPLIT) {
            prefix += "#define emberWindowSplitFlag\n";
        }
        if (depthPass) {
            prefix += "#define emberWindowDepthFlag\n";
        }
        if (BakedPart.of(renderable) != null) {
            prefix += "#define emberBakedFlag\n";   // F3-143
        }
        if (fades(renderable)) {
            prefix += "#define emberFadeFlag\n";   // F3-159
        }
        if (corners(renderable)) {
            prefix += "#define emberCornersFlag\n";   // F3-167
        }
        if (!prefix.contains(TEXTURED) && laysPictures(renderable)
                && renderable.meshPart.mesh.getVertexAttribute(VertexAttributes.Usage.TextureCoordinates) != null) {
            prefix += TEXTURED;   // gdx-gltf asks for the coordinates only for a texture of the model's own (F3-160)
        }
        return instanced(renderable) ? prefix + "#define " + INSTANCED_FLAG + "\n" : prefix;
    }

    private static boolean laysPictures(Renderable renderable) {
        EmberMaterialAttribute a = (EmberMaterialAttribute) renderable.material.get(EmberMaterialAttribute.TYPE);
        return a != null && a.entry != null && a.entry.laysPictures;
    }

    /** Whether it is changing between two levels of detail (F3-159). */
    static boolean fades(Renderable renderable) {
        EmberMaterialAttribute a = (EmberMaterialAttribute) renderable.material.get(EmberMaterialAttribute.TYPE);
        return a != null && a.fade != 0f;
    }

    /** Whether it is drawn with the dark corners that lie in it (F3-167). */
    static boolean corners(Renderable renderable) {
        EmberMaterialAttribute a = (EmberMaterialAttribute) renderable.material.get(EmberMaterialAttribute.TYPE);
        return a != null && a.corners;
    }

    /** The bits of {@link ExtrasAttribute} that the renderable is drawn with. */
    static int extras(Renderable renderable) {
        ExtrasAttribute e = renderable.environment == null ? null
                : (ExtrasAttribute) renderable.environment.get(ExtrasAttribute.TYPE);
        return e == null ? 0 : e.bits;
    }

    /**
     * How the see-through window opens the renderable: {@link #WINDOW_NONE}, {@link #WINDOW_DIRECT} or {@link
     * #WINDOW_SPLIT}. Only the engine's own solid shaders are split: their fragment stages discard nothing else.
     */
    int window(Renderable renderable) {
        if (!seeThrough(renderable)) {
            return WINDOW_NONE;
        }
        EmberMaterialAttribute a = (EmberMaterialAttribute) renderable.material.get(EmberMaterialAttribute.TYPE);
        BlendingAttribute blend = (BlendingAttribute) renderable.material.get(BlendingAttribute.Type);
        return SPLIT.contains(a.entry.file.id()) && (blend == null || !blend.blended)
                && (a.material == null || a.material.depthTest() && a.material.depthWrite())
                ? WINDOW_SPLIT : WINDOW_DIRECT;
    }

    /** The shader that writes the depth of a {@link #WINDOW_SPLIT} renderable before its own shader draws it. */
    Shader windowDepthShader(Renderable renderable) {
        depthPass = true;
        try {
            return getShader(renderable);
        } finally {
            depthPass = false;
        }
    }

    /** Whether the see-through window may open the renderable (F3-081). */
    boolean seeThrough(Renderable renderable) {
        if (!frame.window.active) {
            return false;
        }
        EmberMaterialAttribute a = (EmberMaterialAttribute) renderable.material.get(EmberMaterialAttribute.TYPE);
        return a != null && a.seeThrough();
    }

    /** Whether the renderable is an instanced draw (F3-018). */
    static boolean instanced(Renderable renderable) {
        return renderable.meshPart.mesh != null && renderable.meshPart.mesh.isInstanced();
    }

    @Override
    protected PBRShader createShader(Renderable renderable, PBRShaderConfig config, String prefix) {
        EmberMaterialAttribute a = (EmberMaterialAttribute) renderable.material.get(EmberMaterialAttribute.TYPE);
        if (a == null || a.entry == null) {
            throw new IllegalStateException("A model part without an Ember3D material reached the world pass");
        }
        ShaderEntry key = a.entry;
        long start = System.nanoTime();
        EmberShader shader = compile(renderable, config, prefix, key, key);
        if (shader == null) {
            ShaderEntry fallback = library.devMode() ? library.errorEntry() : library.entry(key.compileFallback);
            shader = compile(renderable, config, prefix, key, fallback);
            if (shader == null && !fallback.id.equals(MaterialLibrary.LAST_FALLBACK)) {
                shader = compile(renderable, config, prefix, key, library.entry(MaterialLibrary.LAST_FALLBACK));
            }
            if (shader == null) {
                shader = compile(renderable, config, prefix, key, library.errorEntry());
            }
            if (shader == null) {
                throw new IllegalStateException("Shader '" + key.id + "' and every fallback failed to compile; "
                        + "see the log");
            }
        }
        compiled++;
        if (library.devMode()) {
            LOG.debug(String.format(Locale.ROOT, "Compiled shader %s variant [%s] in %.1f ms", shader.source,
                    variant(prefix), (System.nanoTime() - start) / 1e6));
        }
        return shader;
    }

    EmberShader compile(Renderable renderable, PBRShaderConfig config, String prefix, ShaderEntry key,
            ShaderEntry source) {
        if (source.problem != null) {
            report(source, prefix, source.problem);
            return null;
        }
        String vs = config.vertexShader;
        String fs = config.fragmentShader;
        EmberShader shader;
        config.vertexShader = source.vertex.text;
        config.fragmentShader = depthPass ? library.windowDepthFragment().text : source.fragment.text;
        try {
            shader = new EmberShader(renderable, config, prefix, key, source, this);
        } finally {
            config.vertexShader = vs;
            config.fragmentShader = fs;
        }
        if (!shader.program.isCompiled()) {
            report(source, prefix, GlslAssembler.mapLog(shader.program.getLog(), GlslAssembler.lineCount(prefix),
                    source.vertex, depthPass ? library.windowDepthFragment() : source.fragment));
            shader.dispose();
            return null;
        }
        return shader;
    }

    @Override
    protected void checkShaderCompilation(ShaderProgram program) {
        // createShader handled compile errors already; gdx-gltf's check would throw or log them again
    }

    /** Disposes every compiled variant (hot reload, a changed default shader); they compile again when drawn. */
    void invalidate() {
        for (Shader s : shaders) {
            s.dispose();
        }
        shaders.clear();
    }

    /** Variants compiled since creation (tests, dev tools). */
    int compiledCount() {
        return compiled;
    }

    /** Compiled variants alive now of the material shader with this ID (F3-020). */
    int variantCount(String shaderId) {
        int n = 0;
        for (int i = 0; i < shaders.size; i++) {
            if (shaders.get(i) instanceof EmberShader s && s.key.id.equals(shaderId)) {
                n++;
            }
        }
        return n;
    }

    /** Compiled variants alive now. */
    int variantCount() {
        return shaders.size;
    }

    /** A white 1x1 texture for texture parameters with no texture. */
    Texture white() {
        if (white == null) {
            Pixmap p = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
            p.setColor(1f, 1f, 1f, 1f);
            p.fill();
            white = new Texture(p);
            p.dispose();
        }
        return white;
    }

    @Override
    public void dispose() {
        super.dispose();
        if (white != null) {
            white.dispose();
            white = null;
        }
    }

    private void report(ShaderEntry source, String prefix, String details) {
        if (!failed.add(source.id + "\n" + prefix)) {
            return;
        }
        LOG.error("Shader '" + source.id + "' failed to compile for variant [" + variant(prefix) + "]; "
                + instead(source) + ":\n" + details);
    }

    /** What happens when a shader does not compile, for the log. */
    String instead(ShaderEntry source) {
        return library.devMode() ? "drawing the error shader (dev run)"
                : "using its fallback '" + source.compileFallback + "'";
    }

    /** The variant's defines, short: "skinningFlag? numBones=..." without the version line. */
    static String variant(String prefix) {
        StringBuilder b = new StringBuilder();
        for (String line : prefix.split("\n")) {
            if (line.startsWith("#define ")) {
                String define = line.substring(8).trim();
                if (define.equals("GLSL3")) {
                    continue;
                }
                b.append(b.length() == 0 ? "" : ", ").append(define.replace(' ', '='));
            }
        }
        return b.toString();
    }
}
