package dev.ember3d.render.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import com.badlogic.gdx.utils.ObjectSet;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.internal.EngineTextures;
import dev.ember3d.assets.internal.ShaderFiles;
import dev.ember3d.assets.internal.ShaderFiles.MaterialFile;
import dev.ember3d.assets.internal.ShaderFiles.Param;
import dev.ember3d.assets.internal.ShaderFiles.ParamType;
import dev.ember3d.assets.internal.ShaderFiles.ShaderFile;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Material;
import dev.ember3d.render.Materials;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.RenderFeature;
import dev.ember3d.render.SeeThroughWindow;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

/**
 * Shaders and materials (F3-011): the built-in shaders, {@code shader}, {@code glsl} and {@code material} assets,
 * and materials made in code. Caches are dropped when the assets' generation changes (hot reload). Render thread only.
 */
public final class MaterialLibrary implements Materials {

    /** The built-in shaders, by ID; their files are {@code ember/shaders/<name>.shader.json} on the classpath. */
    public static final List<String> BUILT_IN = List.of("ember.pbr", "ember.toon", "ember.unlit", "ember.emissive",
            "ember.water", "ember.dissolve", "ember.scroll", "ember.rim", "ember.hologram", "ember.grass",
            "ember.ground", "ember.greybox", "ember.terrain", "ember.terrain_pbr", "ember.surface", "ember.surface_worn",
            "ember.sight", "ember.scope");
    /** The built-in post effect shaders (F3-014), files as the material shaders'. */
    public static final List<String> BUILT_IN_POST = List.of("ember.glow", "ember.pixelate", "ember.grade",
            "ember.vignette", "ember.fade", "ember.edges", "ember.fxaa", "ember.focus", "ember.motion");
    /** The engine's own pictures, the see-through window's masks (F3-081): {@code ember/textures/<name>.png}. */
    static final List<String> BUILT_IN_TEXTURES = List.of(SeeThroughWindow.SOFT_MASK, SeeThroughWindow.LEAFY_MASK);
    /** The one material that needs no asset, with the shader of the same name (F3-170); level shapes are drawn with it. */
    static final String GREYBOX = "ember.greybox";
    /** The shader drawn in dev runs where a shader failed. */
    static final String ERROR_SHADER = "ember.error";
    /** The internal shader of the outline pass (F3-015). */
    static final String OUTLINE_SHADER = "ember.outline";
    /** The internal shader of {@code LightCone} (F3-074). */
    static final String LIGHT_CONE_SHADER = "ember.light_cone";
    /** The internal shader of particles with soft edges (F3-120). */
    static final String PARTICLE_SHADER = "ember.particle";
    /** The internal effect of exposure, tone mapping and table (F3-153). */
    static final String TONE_SHADER = "ember.tone";
    /** What a stage gets where colours may be brighter than white (F3-153). */
    static final String HDR_DEFINE = "#define EMBER_HDR\n";
    /** Each surface has the tone curve itself (F3-167). */
    static final String TONE_DEFINE = "#define emberToneFlag\n";
    /** The last fallback of every shader. */
    static final String LAST_FALLBACK = "ember.unlit";

    private static final Log LOG = Log.get("render");

    /** Compiles the variants a world needs (the world pass). */
    interface WarmUp {
        void warmUp(World world);
    }

    /** IDs that begin with this are the editor's own and are in no manifest. */
    private static final String EDITOR = "editor.";

    private record ShaderPreview(ShaderFile file, Map<String, String> glsl) {
    }

    private final QualityTier tier;
    private boolean devMode;
    /** The GPU reads the depth buffer in the shader (F3-016): {@code GL_ARM_shader_framebuffer_fetch_depth_stencil}. */
    private boolean depthFetch;
    private String defaultShader = "ember.pbr";
    private Assets assets;
    private WarmUp warmUp;
    /** Compiled variants per shader ID, from the world pass's shader provider (F3-020); null before one exists. */
    private java.util.function.ToIntFunction<String> variants;
    private int generation = Integer.MIN_VALUE;
    private int unloads;
    private int stamp;
    private final Map<String, ShaderFile> builtIns = new java.util.HashMap<>();
    private final ObjectMap<String, ShaderFile> shaderFiles = new ObjectMap<>();
    private final ObjectMap<String, ShaderEntry> entries = new ObjectMap<>();
    private final ObjectMap<String, ShaderEntry> postEntries = new ObjectMap<>();
    private final ObjectMap<String, Material> assetMaterials = new ObjectMap<>();
    /** Unsaved content from the editor (F3-107); it stays over a hot reload. */
    private final ObjectMap<String, JsonValue> previews = new ObjectMap<>();
    /** Unsaved shaders (F3-119) and their GLSL by ID. */
    private final ObjectMap<String, ShaderPreview> shaderPreviews = new ObjectMap<>();
    private final ObjectMap<String, Texture> textures = new ObjectMap<>();
    private final ObjectMap<String, Texture> builtInTextures = new ObjectMap<>();
    private GlslAssembler.Result windowDepth;
    /** By model asset; weak, as models made in code come and go while playing (F3-183). */
    private final Map<Object, ObjectMap<String, String>> extras = new WeakHashMap<>();
    private final Array<Material> created = new Array<>(false, 8);
    private final ObjectSet<String> reported = new ObjectSet<>();

    public MaterialLibrary(QualityTier tier, boolean devMode) {
        this.tier = Objects.requireNonNull(tier, "tier");
        this.devMode = devMode;
    }

    /** Whether the scene's colours may be brighter than white (F3-153). */
    boolean hdr() {
        return has(RenderFeature.BRIGHT_TARGET);
    }

    /** Whether a part of the dark mood is built into what is drawn (F3-167); on SEMIREALISTIC each is. */
    boolean has(RenderFeature feature) {
        return tier != QualityTier.LOW_POLY || features.contains(feature);
    }

    /** Whether each surface has the tone curve itself, as nothing after it still has colours above white. */
    boolean toneInSurface() {
        return tier == QualityTier.LOW_POLY && has(RenderFeature.TONE_MAPPING) && !hdr();
    }

    /** The parts that LOW_POLY draws from now on; what was made for others has to be made anew. */
    void setFeatures(java.util.Set<RenderFeature> next) {
        features.clear();
        features.addAll(next);
        stamp++;
    }

    private final java.util.Set<RenderFeature> features = java.util.EnumSet.noneOf(RenderFeature.class);

    /** The quality tier shaders are chosen for. */
    public QualityTier tier() {
        return tier;
    }

    /** The assets materials, shaders and textures come from. */
    public void bind(Assets assets) {
        this.assets = assets;
        sync();
    }

    public void setDefaultShader(String shaderId) {
        if (shaderId == null || shaderId.isBlank()) {
            throw new IllegalArgumentException("defaultShader must be a shader ID, e.g. \"ember.pbr\"");
        }
        this.defaultShader = shaderId;
        stamp++;
    }

    public String defaultShader() {
        return defaultShader;
    }

    void setVariantCounter(java.util.function.ToIntFunction<String> variants) {
        this.variants = variants;
    }

    @Override
    public List<String> shaderReport(List<String> out) {
        Objects.requireNonNull(out, "out");
        sync();
        List<String> ids = new ArrayList<>();
        for (String id : entries.keys()) {
            ids.add(id);
        }
        java.util.Collections.sort(ids);
        for (String id : ids) {
            ShaderEntry e = entries.get(id);
            StringBuilder b = new StringBuilder(id);
            int n = variants == null ? 0 : variants.applyAsInt(id);
            b.append("  ").append(n).append(n == 1 ? " variant" : " variants");
            if (!e.file.id().equals(id)) {
                b.append("  (drawn with '").append(e.file.id()).append("' for this tier)");
            }
            if (e.problem != null) {
                b.append("  PROBLEM: ").append(firstLine(e.problem));
            }
            out.add(b.toString());
        }
        ids.clear();
        for (String id : postEntries.keys()) {
            ids.add(id);
        }
        java.util.Collections.sort(ids);
        for (String id : ids) {
            ShaderEntry e = postEntries.get(id);
            StringBuilder b = new StringBuilder(id).append("  post effect");
            if (e == null) {
                b.append("  (skipped: no post shader for this tier)");
            } else {
                if (!e.file.id().equals(id)) {
                    b.append("  (drawn with '").append(e.file.id()).append("' for this tier)");
                }
                if (e.problem != null) {
                    b.append("  PROBLEM: ").append(firstLine(e.problem));
                }
            }
            out.add(b.toString());
        }
        return out;
    }

    /** The text up to its first line break (String.lines needs Android API 33). */
    private static String firstLine(String text) {
        int end = text.indexOf('\n');
        return end < 0 ? text : text.substring(0, end);
    }

    void setWarmUp(WarmUp warmUp) {
        this.warmUp = warmUp;
    }

    public boolean devMode() {
        return devMode;
    }

    /** Dev runs: misuse throws and failed shaders draw the error shader; release builds log once and fall back. */
    public void setDevMode(boolean devMode) {
        this.devMode = devMode;
    }

    /**
     * Whether {@code sceneDepth} shaders read the depth buffer directly ({@code gl_LastFragDepthARM}, F3-016) instead
     * of a copy. Set once from the GL extensions before the first shader is assembled.
     */
    public void setDepthFetch(boolean depthFetch) {
        this.depthFetch = depthFetch;
    }

    public boolean depthFetch() {
        return depthFetch;
    }

    /** The bound assets, or null. */
    Assets assets() {
        return assets;
    }

    /** Increases whenever resolved shaders and materials may have changed; holders re-resolve when it does. */
    public int stamp() {
        sync();
        return stamp;
    }

    /** Drops the caches after a hot reload. Cheap when nothing changed. */
    void sync() {
        int g = assets == null ? 0 : assets.generation();
        if (g == generation) {
            if (assets != null && assets.unloads() != unloads) {
                unloads = assets.unloads();
                forgetUnloaded();
            }
            return;
        }
        generation = g;
        stamp++;
        shaderFiles.clear();
        entries.clear();
        postEntries.clear();
        assetMaterials.clear();
        textures.clear();
        extras.clear();
        reported.clear();
        repointCreated();
    }

    /** Materials made in code go with what they were made for, such as a piece of a land. */
    private void forgetUnloaded() {
        for (String id : assetMaterials.keys().toArray()) {
            if (!assets.contains(id) && !previews.containsKey(id) && !id.equals(GREYBOX)) {
                assetMaterials.remove(id);
            }
        }
    }

    private void repointCreated() {
        for (Material m : created) {
            try {
                RenderAccess.hooks().setShader(m, shaderFile(m.shader()));
            } catch (RuntimeException e) {
                LOG.error("Material made in code keeps its old shader '" + m.shader() + "': " + e.getMessage());
            }
        }
    }

    // ---- Materials ----

    @Override
    public Material get(String materialId) {
        sync();
        Material m = assetMaterials.get(materialId);
        if (m != null) {
            return m;
        }
        JsonValue preview = previews.get(materialId);
        m = read(materialId, preview != null ? preview : materialId.equals(GREYBOX) ? shaderOnly(GREYBOX)
                : require(materialId, "material"));
        assetMaterials.put(materialId, m);
        return m;
    }

    private static JsonValue shaderOnly(String shaderId) {
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        out.addChild("version", new JsonValue(1L));
        out.addChild("shader", new JsonValue(shaderId));
        return out;
    }

    @Override
    public void preview(String materialId, JsonValue content) {
        sync();
        if (!materialId.startsWith(EDITOR)) {
            require(materialId, "material");
        }
        if (content == null) {
            if (previews.remove(materialId) == null) {
                return;
            }
            assetMaterials.remove(materialId);
        } else {
            assetMaterials.put(materialId, read(materialId, content));
            previews.put(materialId, content);
        }
        stamp++;
    }

    @Override
    public List<String> previewShader(String shaderId, JsonValue content, Map<String, String> glsl) {
        sync();
        if (!shaderId.startsWith(EDITOR)) {
            require(shaderId, "shader");
        }
        if (content == null) {
            if (shaderPreviews.remove(shaderId) != null) {
                shaderChanged(shaderId);
            }
            return List.of();
        }
        List<String> problems = new ArrayList<>();
        ShaderFile file = ShaderFiles.shader(shaderId, content, shaderId, problems);
        if (file == null) {
            return problems;
        }
        ShaderPreview next = new ShaderPreview(file, Map.copyOf(glsl));
        String wrong = compileProblem(file, id -> next.glsl.containsKey(id) ? next.glsl.get(id) : glsl(id));
        if (wrong != null) {
            return List.of(wrong.split("\n"));
        }
        shaderPreviews.put(shaderId, next);
        shaderChanged(shaderId);
        return List.of();
    }

    /** What is resolved from shaders is resolved again; the files of the others stay read. */
    private void shaderChanged(String shaderId) {
        shaderFiles.remove(shaderId);
        entries.clear();
        postEntries.clear();
        assetMaterials.clear();
        repointCreated();
        stamp++;
    }

    /**
     * Compiles a shader once, a material's without light: all that a file adds to the engine's chunks is in that
     * variant. Returns the messages with their places, or null. Without OpenGL it is only put together.
     */
    private String compileProblem(ShaderFile file, GlslAssembler.Sources sources) {
        boolean post = file.isPost();
        GlslAssembler.Result vs;
        GlslAssembler.Result fs;
        try {
            vs = GlslAssembler.assemble(GlslAssembler.header(true, file.params(), post), file.vertex(), sources);
            fs = GlslAssembler.assemble(GlslAssembler.header(false, file.params(), post, file.readsSceneDepth(),
                    depthFetch), file.fragment(), sources);
        } catch (GlslAssembler.AssemblyException e) {
            return e.getMessage();
        }
        if (Gdx.gl == null) {
            return null;
        }
        String prefix = Glsl.versionPrefix() + (hdr() && (!post || file.hdr()) ? HDR_DEFINE : "")
                + (post ? "" : "#define normalFlag\n#define textureFlag\n");
        com.badlogic.gdx.graphics.glutils.ShaderProgram program =
                new com.badlogic.gdx.graphics.glutils.ShaderProgram(prefix + vs.text, prefix + fs.text);
        try {
            return program.isCompiled() || program.getLog().isBlank() ? null   // no message: there is no real OpenGL
                    : GlslAssembler.mapLog(program.getLog(), GlslAssembler.lineCount(prefix), vs, fs);
        } finally {
            program.dispose();
        }
    }

    @Override
    public List<String> shaders() {
        List<String> out = new ArrayList<>(BUILT_IN);
        if (assets != null) {
            for (String id : assets.ids()) {
                if ("shader".equals(assets.type(id)) && assets.isLoaded(id)) {
                    try {
                        materialShader(id);
                        out.add(id);
                    } catch (IllegalArgumentException e) {
                        // a post effect, or a file with mistakes, which its own load reports
                    }
                }
            }
        }
        return out;
    }

    /** The shaders that can be post effects; one with mistakes is left out, as its own load reports it. */
    List<String> postShaders() {
        List<String> out = new ArrayList<>(BUILT_IN_POST);
        if (assets != null) {
            for (String id : assets.ids()) {
                if ("shader".equals(assets.type(id)) && assets.isLoaded(id)) {
                    try {
                        postShader(id);
                        out.add(id);
                    } catch (IllegalArgumentException e) {
                        // a material's
                    }
                }
            }
        }
        return out;
    }

    private Material read(String materialId, JsonValue json) {
        List<String> problems = new ArrayList<>();
        String where = materialId.startsWith(EDITOR) || materialId.equals(GREYBOX) ? materialId : assets.path(materialId);
        MaterialFile file = ShaderFiles.material(materialId, json, where, problems);
        if (file == null) {
            throw new IllegalArgumentException("Invalid material '" + materialId + "':\n  " + String.join("\n  ", problems));
        }
        ShaderFile shader = materialShader(file.shader());
        Material m = RenderAccess.hooks().newMaterial(materialId, shader);
        ParamTable table = RenderAccess.hooks().table(m);
        float[] v = new float[4];
        for (Map.Entry<String, JsonValue> e : file.params().entrySet()) {
            Param p = shader.param(e.getKey());
            if (p == null) {
                problems.add(where + ": params." + e.getKey() + ": shader '" + shader.id() + "' has no parameter '"
                        + e.getKey() + "'; parameters: " + shader.paramNames());
                continue;
            }
            String problem = ShaderFiles.value(p.type(), e.getValue(), v);
            if (problem != null) {
                problems.add(where + ": params." + e.getKey() + ": " + problem);
            } else if (p.type() == ParamType.TEXTURE) {
                table.setTexture(p.name(), e.getValue().asString());
            } else {
                table.set(p.name(), p.type().size, p.type() == ParamType.COLOR, v[0], v[1], v[2], v[3]);
            }
        }
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException("Invalid material '" + materialId + "':\n  " + String.join("\n  ", problems));
        }
        m.setBlend(Material.Blend.valueOf(file.blend().toUpperCase(java.util.Locale.ROOT)))
                .setCull(Material.Cull.valueOf(file.cull().toUpperCase(java.util.Locale.ROOT)))
                .setDepthTest(file.depthTest()).setDepthWrite(file.depthWrite()).setQueue(file.queue())
                .setOcclusion(file.occlusion());
        return m;
    }

    @Override
    public Material create(String shaderId) {
        sync();
        Material m = RenderAccess.hooks().newMaterial(null, materialShader(shaderId));
        created.add(m);
        return m;
    }

    @Override
    public void destroy(Material material) {
        Objects.requireNonNull(material, "material");
        if (material.id() != null) {
            throw new IllegalArgumentException(material.id() + " is an asset material; only materials from create() "
                    + "are destroyed");
        }
        if (created.removeValue(material, true)) {
            RenderAccess.hooks().destroy(material);
        }
    }

    @Override
    public void warmUp(World world) {
        Objects.requireNonNull(world, "world");
        if (warmUp != null) {
            warmUp.warmUp(world);
        }
    }

    /** Materials made in code and not destroyed (tests, dev tools). */
    public int createdCount() {
        return created.size;
    }

    // ---- shaders ----

    /**
     * The parsed file of a shader: a built-in or a {@code shader} asset.
     *
     * @throws IllegalArgumentException for an unknown ID or an invalid file
     */
    public ShaderFile shaderFile(String shaderId) {
        Objects.requireNonNull(shaderId, "shaderId");
        if (shaderId.startsWith("ember.")) {
            ShaderFile builtIn = builtIn(shaderId);
            if (builtIn == null) {
                throw new IllegalArgumentException("Unknown built-in shader '" + shaderId + "'; built-in shaders: "
                        + String.join(", ", BUILT_IN) + "; built-in post effects: " + String.join(", ", BUILT_IN_POST));
            }
            return builtIn;
        }
        ShaderFile file = shaderFiles.get(shaderId);
        if (file != null) {
            return file;
        }
        ShaderPreview preview = shaderPreviews.get(shaderId);
        if (preview != null) {
            return preview.file;
        }
        JsonValue json = require(shaderId, "shader");
        List<String> problems = new ArrayList<>();
        file = ShaderFiles.shader(shaderId, json, assets.path(shaderId), problems);
        if (file == null) {
            throw new IllegalArgumentException("Invalid shader '" + shaderId + "':\n  " + String.join("\n  ", problems));
        }
        shaderFiles.put(shaderId, file);
        return file;
    }

    /**
     * The shader drawn for an ID: the shader itself, or its fallback chain when it does not support the quality tier
     * (logged once). Its stages are assembled; a problem there is kept in the entry and reported when it compiles.
     *
     * @throws IllegalArgumentException for an unknown ID or an invalid file
     */
    ShaderEntry entry(String shaderId) {
        sync();
        ShaderEntry entry = entries.get(shaderId);
        if (entry != null) {
            return entry;
        }
        ShaderFile file = materialShader(shaderId);
        int hops = 0;
        while (!file.tiers().contains(tier.name())) {
            String next = file.fallback() != null ? file.fallback() : LAST_FALLBACK;
            if (next.equals(file.id()) || ++hops > 8) {
                throw new IllegalArgumentException("Shader '" + shaderId + "' and its fallbacks do not support "
                        + tier.name());
            }
            LOG.info("Shader '" + file.id() + "' does not support " + tier.name() + "; using its fallback '" + next
                    + "'");
            file = shaderFile(next);
        }
        String compileFallback = file.fallback() != null ? file.fallback() : LAST_FALLBACK;
        GlslAssembler.Result vs = null;
        GlslAssembler.Result fs = null;
        String problem = null;
        try {
            vs = GlslAssembler.assemble(GlslAssembler.header(true, file.params()), file.vertex(), this::glsl);
            fs = GlslAssembler.assemble(GlslAssembler.header(false, file.params(), false, file.readsSceneDepth(),
                    depthFetch), file.fragment(), this::glsl);
        } catch (GlslAssembler.AssemblyException e) {
            problem = e.getMessage();
        }
        entry = new ShaderEntry(shaderId, file, compileFallback, vs, fs, problem);
        entries.put(shaderId, entry);
        return entry;
    }

    /** A shader file that materials may use: not a post effect. */
    ShaderFile materialShader(String shaderId) {
        ShaderFile file = shaderFile(shaderId);
        if (file.isPost()) {
            throw new IllegalArgumentException("Shader '" + shaderId + "' is a post effect; add it with "
                    + "renderer.postEffects().add(\"" + shaderId + "\")");
        }
        return file;
    }

    /** A shader file that the post effect chain may use (F3-014). */
    public ShaderFile postShader(String shaderId) {
        sync();
        ShaderFile file = shaderFile(shaderId);
        if (!file.isPost()) {
            throw new IllegalArgumentException("Shader '" + shaderId + "' is not a post effect (its features lack "
                    + "\"post\"); use it in a material");
        }
        return file;
    }

    /**
     * The post shader drawn for an ID (F3-014): the shader, or its fallback chain when it does not support the tier;
     * null when no post shader of the chain does (logged once). Stages use the post header.
     */
    ShaderEntry postEntry(String shaderId) {
        sync();
        if (postEntries.containsKey(shaderId)) {
            return postEntries.get(shaderId);
        }
        ShaderFile file = postShader(shaderId);
        int hops = 0;
        while (file != null && !file.tiers().contains(tier.name())) {
            String next = file.fallback();
            if (next == null || ++hops > 8) {
                report("post:" + shaderId, "Post effect '" + shaderId + "' does not support " + tier.name()
                        + " and has no post fallback; it is skipped");
                file = null;
            } else {
                ShaderFile f = shaderFile(next);
                if (!f.isPost()) {
                    report("post:" + shaderId, "Post effect '" + file.id() + "' falls back to '" + next
                            + "', which is not a post effect; it is skipped");
                    file = null;
                } else {
                    LOG.info("Post effect '" + file.id() + "' does not support " + tier.name() + "; using '" + next
                            + "'");
                    file = f;
                }
            }
        }
        ShaderEntry entry = null;
        if (file != null) {
            GlslAssembler.Result vs = null;
            GlslAssembler.Result fs = null;
            String problem = null;
            try {
                vs = GlslAssembler.assemble(GlslAssembler.header(true, file.params(), true), file.vertex(),
                        this::glsl);
                fs = GlslAssembler.assemble(GlslAssembler.header(false, file.params(), true), file.fragment(),
                        this::glsl);
            } catch (GlslAssembler.AssemblyException e) {
                problem = e.getMessage();
            }
            entry = new ShaderEntry(shaderId, file, null, vs, fs, problem);
        }
        postEntries.put(shaderId, entry);
        return entry;
    }

    /** Binds {@code assets} and returns {@link #entry} (tests). */
    ShaderEntry entryFor(Assets assets, String shaderId) {
        bind(assets);
        return entry(shaderId);
    }

    /** The entry of the error shader. */
    ShaderEntry errorEntry() {
        return entry(ERROR_SHADER);
    }

    /** GLSL text: an engine chunk ({@code ember/...}) or a {@code glsl} asset; null when there is none. */
    String glsl(String id) {
        if (id.startsWith(GlslAssembler.CHUNK_PREFIX)) {
            return GlslAssembler.chunk(id);
        }
        for (ShaderPreview p : shaderPreviews.values()) {
            if (p.glsl.containsKey(id)) {
                return p.glsl.get(id);
            }
        }
        if (assets == null || !assets.contains(id)) {
            return null;
        }
        return assets.get(id, String.class);
    }

    /**
     * The see-through window's mask (F3-081): the engine's own picture or a loaded texture asset, else {@code
     * fallback}, with one error in the log. Null without GL.
     */
    Texture mask(String id, String fallback) {
        Texture own = builtInTexture(id);
        if (own != null || Gdx.gl == null) {
            return own;
        }
        String problem = assets == null || !assets.contains(id) ? "is not in the manifest"
                : !"texture".equals(assets.type(id)) ? "is a " + assets.type(id) + ", not a texture"
                : !assets.isLoaded(id) ? "is not loaded (its group is not loaded)" : null;
        if (problem == null) {
            return texture(id);
        }
        report("mask:" + id, "The see-through window's mask '" + id + "' " + problem + "; '" + fallback
                + "' is used. The engine's own: " + String.join(", ", BUILT_IN_TEXTURES));
        return builtInTexture(fallback);
    }

    /** One of {@link #BUILT_IN_TEXTURES}, loaded at its first use; null for other IDs and without GL. */
    private Texture builtInTexture(String id) {
        Texture t = builtInTextures.get(id);
        if (t == null && Gdx.gl != null && BUILT_IN_TEXTURES.contains(id)) {
            t = EngineTextures.load(id.substring("ember.".length()));
            builtInTextures.put(id, t);
        }
        return t;
    }

    /** The fragment stage that writes only depth, for the see-through window (F3-081). */
    GlslAssembler.Result windowDepthFragment() {
        if (windowDepth == null) {
            windowDepth = GlslAssembler.assemble(GlslAssembler.header(false, List.of()),
                    "ember/see_through_depth.frag", this::glsl);
        }
        return windowDepth;
    }

    /** Disposes the engine's own textures; the renderer calls it at the end. */
    void dispose() {
        for (Texture t : builtInTextures.values()) {
            t.dispose();
        }
        builtInTextures.clear();
    }

    /** The pictures of views (F3-123), under the IDs the game gave them. */
    private final ObjectMap<String, java.util.function.Supplier<Texture>> viewTextures = new ObjectMap<>();

    void addViewTexture(String id, java.util.function.Supplier<Texture> texture) {
        viewTextures.put(id, texture);
    }

    void removeViewTexture(String id) {
        viewTextures.remove(id);
    }

    /** Why a view cannot have this ID for its texture; null when it can. */
    String textureTaken(String id) {
        return viewTextures.containsKey(id) ? "is another view's texture"
                : assets != null && assets.contains(id) ? "is in the manifest" : null;
    }

    /** A texture asset for a texture parameter; null (and logged once) when it cannot be had. */
    Texture texture(String id) {
        Texture t = textures.get(id);
        if (t == null && viewTextures.size > 0 && viewTextures.containsKey(id)) {
            return viewTextures.get(id).get();
        }
        if (t != null) {
            return t;
        }
        try {
            t = assets.get(id, Texture.class);
            textures.put(id, t);
            if (devMode && alphaOnly(t) && reported.add("alpha-only:" + id)) {
                LOG.warn("Texture '" + id + "' has only an alpha channel, so a shader reads 0 in red, green and blue;"
                        + " save it as grey or colour (F3-077)");
            }
            return t;
        } catch (RuntimeException e) {
            if (devMode) {
                throw new IllegalStateException("Texture parameter names '" + id + "': " + e.getMessage(), e);
            }
            report(id, "Texture parameter names '" + id + "': " + e.getMessage() + "; drawn white");
            return null;
        }
    }

    /** A guard (F3-077): the assets turn grey pictures into colour, so this should not happen. */
    private static boolean alphaOnly(Texture texture) {
        com.badlogic.gdx.graphics.TextureData data = texture.getTextureData();
        return data != null && data.getFormat() == com.badlogic.gdx.graphics.Pixmap.Format.Alpha;
    }

    /** Logs a problem once per key (release builds). */
    void report(String key, String message) {
        if (reported.add(key)) {
            LOG.error(message);
        }
    }

    /** The material IDs that glTF materials name in their extras, by glTF material name; cached per model asset. */
    ObjectMap<String, String> extrasMaterials(Object asset, ExtrasReader reader) {
        ObjectMap<String, String> map = extras.get(asset);
        if (map == null) {
            map = reader.read(asset);
            extras.put(asset, map);
        }
        return map;
    }

    /** Reads {@code extras.ember.material} of a model asset's glTF materials (gdx-gltf types stay in the world pass). */
    interface ExtrasReader {
        ObjectMap<String, String> read(Object asset);
    }

    /** Whether the manifest lists a {@code material} asset of this ID whose group is loaded. */
    boolean hasMaterialAsset(String id) {
        return assets != null && assets.contains(id) && assets.isLoaded(id);
    }

    private JsonValue require(String id, String type) {
        if (assets == null) {
            throw new IllegalStateException("No assets bound to the renderer");
        }
        if (!assets.contains(id)) {
            String hint = type.equals("shader") ? "; built-in shaders: " + String.join(", ", BUILT_IN) : "";
            try {
                assets.get(id, JsonValue.class);   // throws with the closest IDs
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(e.getMessage() + hint, e);
            }
            throw new IllegalArgumentException("Unknown " + type + " '" + id + "'" + hint);
        }
        return assets.get(id, JsonValue.class);
    }

    private ShaderFile builtIn(String id) {
        ShaderFile file = builtIns.get(id);
        if (file != null) {
            return file;
        }
        if (!BUILT_IN.contains(id) && !BUILT_IN_POST.contains(id) && !id.equals(ERROR_SHADER)
                && !id.equals(OUTLINE_SHADER) && !id.equals(LIGHT_CONE_SHADER)
                && !id.equals(PARTICLE_SHADER) && !id.equals(TONE_SHADER)) {
            return null;
        }
        String path = GlslAssembler.CHUNK_PREFIX + id.substring("ember.".length()) + ".shader.json";
        String text = GlslAssembler.chunk(path);
        if (text == null) {
            throw new IllegalStateException("Built-in shader file missing from the classpath: " + path);
        }
        List<String> problems = new ArrayList<>();
        file = ShaderFiles.shader(id, new JsonReader().parse(text), path, problems);
        if (file == null) {
            throw new IllegalStateException("Invalid built-in shader " + path + ": " + problems);
        }
        builtIns.put(id, file);
        return file;
    }
}
