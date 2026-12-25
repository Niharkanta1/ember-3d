package dev.ember3d.render.internal;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.Disposable;
import dev.ember3d.assets.internal.ShaderFiles.Param;
import dev.ember3d.assets.internal.ShaderFiles.ParamType;
import dev.ember3d.assets.internal.ShaderFiles.ShaderFile;
import dev.ember3d.core.Log;
import dev.ember3d.render.PostEffect;
import dev.ember3d.render.PostEffects;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.RenderFeature;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The post effect chain (F3-014): the game's list of effects and the GL work that runs it. When at least one effect is
 * enabled, {@link #begin} binds the scene target for the world pass and {@link #finish} draws the effects in order,
 * the last one into the window. With none enabled it does nothing and creates nothing. Render thread only.
 */
public final class PostChain implements PostEffects, Disposable {

    /** The built-in effect whose bright and blur steps the chain runs before its shader. */
    static final String GLOW = "ember.glow";
    /** The built-in effect that makes the world and the effects before it draw at a lower resolution (ADR3-011). */
    static final String PIXELATE = "ember.pixelate";

    /** The built-in effect that grades for the environment (F3-072). */
    static final String GRADE = "ember.grade";

    /** The built-in effects of F3-158; the first is also added by the graphics settings. */
    static final String FXAA = "ember.fxaa";
    static final String FOCUS = "ember.focus";
    static final String MOTION = "ember.motion";

    private static final Log LOG = Log.get("render");
    private static final int UNIT_SOURCE = 0;
    private static final int UNIT_DEPTH = 1;
    private static final int UNIT_GLOW = 2;
    private static final int UNIT_ADAPTED = 3;
    private static final int UNIT_PARAMS = 4;
    private static final int UNIT_FOG = 9;
    /** Fields each way that the brightness is measured in (F3-153). */
    private static final int MEASURED = 32;

    /** A compiled post program and its uniform locations; {@code program} is null when compiling failed. */
    static final class Program {
        final ShaderEntry entry;
        final ShaderProgram program;
        final String problem;
        final int[] params;
        final int source;
        final int depth;
        final int texelSize;
        final int time;
        final int deltaTime;
        final int screenSize;
        final int cameraNearFar;
        final int glow;
        final int blurStep;
        final int stops;
        final int autoShare;
        final int adapted;
        final int adaptRange;
        final int back;
        final int shutter;
        final int fogPicture;
        final int fogBehind;
        final int fogOver;

        Program(ShaderEntry entry, ShaderProgram program, String problem) {
            this.entry = entry;
            this.program = program;
            this.problem = problem;
            List<Param> declared = entry == null ? List.of() : entry.file.params();
            params = new int[declared.size()];
            if (program == null) {
                source = depth = texelSize = time = deltaTime = screenSize = cameraNearFar = glow = blurStep = -1;
                stops = autoShare = adapted = adaptRange = back = shutter = fogPicture = fogBehind = fogOver = -1;
                return;
            }
            for (int i = 0; i < params.length; i++) {
                params[i] = program.fetchUniformLocation("u_" + declared.get(i).name(), false);
            }
            source = program.fetchUniformLocation("u_source", false);
            depth = program.fetchUniformLocation("u_depth", false);
            texelSize = program.fetchUniformLocation("u_texelSize", false);
            time = program.fetchUniformLocation("u_time", false);
            deltaTime = program.fetchUniformLocation("u_deltaTime", false);
            screenSize = program.fetchUniformLocation("u_screenSize", false);
            cameraNearFar = program.fetchUniformLocation("u_cameraNearFar", false);
            glow = program.fetchUniformLocation("u_glow", false);
            blurStep = program.fetchUniformLocation("u_blurStep", false);
            stops = program.fetchUniformLocation("u_emberStops", false);
            autoShare = program.fetchUniformLocation("u_emberAutoShare", false);
            adapted = program.fetchUniformLocation("u_emberAdapted", false);
            adaptRange = program.fetchUniformLocation("u_emberAdaptRange", false);
            back = program.fetchUniformLocation("u_emberBack", false);
            fogPicture = program.fetchUniformLocation("u_emberFogPicture", false);
            fogBehind = program.fetchUniformLocation("u_emberFogBehind", false);
            fogOver = program.fetchUniformLocation("u_emberFogOver", false);
            shutter = program.fetchUniformLocation("u_emberShutter", false);
        }
    }

    private final MaterialLibrary library;
    private final Array<PostEffect> effects = new Array<>(true, 8);
    /** The effects that are drawn: its own, or another chain's. */
    private Array<PostEffect> used = effects;
    /** This frame's effects to draw, with their shader entries: filled by {@link #plan()}. */
    private final Array<PostEffect> planned = new Array<>(true, 8);
    private final Array<ShaderEntry> plannedEntries = new Array<>(true, 8);
    /** For each planned effect its place in the shown environment's list, or -1. */
    private final IntArray plannedPlaces = new IntArray();
    private GpuTimes times;
    private final FrameUniforms frame = new FrameUniforms();
    private final Map<ShaderEntry, Program> programs = new IdentityHashMap<>();
    private final Map<ShaderEntry, Program> brightPrograms = new IdentityHashMap<>();
    private final Map<ShaderEntry, Program> blurPrograms = new IdentityHashMap<>();
    private final Map<ShaderEntry, Program> downPrograms = new IdentityHashMap<>();
    private final Map<ShaderEntry, Program> upPrograms = new IdentityHashMap<>();
    private final Map<ShaderEntry, Program> measurePrograms = new IdentityHashMap<>();
    private final Map<ShaderEntry, Program> adaptPrograms = new IdentityHashMap<>();
    private final Map<ShaderEntry, Program> halfPrograms = new IdentityHashMap<>();
    private final Map<ShaderEntry, Program> spreadPrograms = new IdentityHashMap<>();
    private final Map<ShaderEntry, Program> resolvePrograms = new IdentityHashMap<>();
    /** What the graphics settings say (F3-158). */
    private PostSettings settings = new PostSettings();
    /** Smooth edges as the settings want them, not in the game's list. */
    private PostEffect smooth;
    /** What the world is drawn into this frame when a pixel has several samples, else null. */
    private Multisampled multi;
    private final CameraMotion motion = new CameraMotion();
    /** Exposure, tone mapping and table (F3-153), after the effects that work on light; null on LOW_POLY. */
    private PostEffect tone;
    /** Where it is in the plan, or -1. */
    private int toneIndex = -1;
    /** The exposure found by itself this frame, or null. */
    private Texture adapted;
    private boolean adaptedFirst;
    private EnvironmentStage environment;
    /** The environment's own grading, after the game's effects and not in their list; null until it is needed. */
    private PostEffect grade;
    private final Color tint = new Color();
    private RenderTargets targets;
    private float renderScale = 1f;
    private Program errorProgram;
    private Mesh triangle;
    private int stamp = Integer.MIN_VALUE;
    private boolean active;
    /** This frame's first planned pixelate effect, or -1 (set by {@link #plan()}). */
    private int pixelIndex = -1;
    /** The scene target's size this frame: the window's, or smaller under pixelate. */
    private int sceneWidth = 1;
    private int sceneHeight = 1;
    /** This frame's scene depth copy exists (F3-016). */
    private boolean depthCopied;
    private int drawsLastFrame;
    /** Where the last effect writes (F3-123): a view's texture, or null for the window from this corner on. */
    private FrameBuffer out;
    private int outX;
    private int outY;

    public PostChain(MaterialLibrary library) {
        this.library = Objects.requireNonNull(library, "library");
    }

    /** Grades at the end of the chain while the environment asks for it (F3-072). */
    void setEnvironment(EnvironmentStage environment) {
        this.environment = environment;
    }

    private boolean low() {
        return library.tier() == QualityTier.LOW_POLY;
    }

    void setSettings(PostSettings settings) {
        this.settings = settings;
    }

    /** Where the camera is this frame, for motion blur; before {@link #finish}. */
    void follow(Camera camera, float delta) {
        motion.follow(camera, delta);
    }

    /** Draws another chain's effects, with their values, in place of its own (F3-123); null for its own. */
    void useEffectsOf(PostChain other) {
        used = other == null ? effects : other.effects;
    }

    // ---- PostEffects ----

    @Override
    public PostEffect add(String shaderId) {
        return insert(effects.size, shaderId);
    }

    @Override
    public PostEffect insert(int index, String shaderId) {
        Objects.requireNonNull(shaderId, "shaderId");
        if (index < 0 || index > effects.size) {
            throw new IndexOutOfBoundsException("index " + index + " is outside 0 to " + effects.size);
        }
        PostEffect effect = create(shaderId);
        effects.insert(index, effect);
        return effect;
    }

    @Override
    public boolean remove(PostEffect effect) {
        return effects.removeValue(effect, true);
    }

    @Override
    public void clear() {
        effects.clear();
    }

    @Override
    public int size() {
        return effects.size;
    }

    @Override
    public PostEffect get(int index) {
        if (index < 0 || index >= effects.size) {
            throw new IndexOutOfBoundsException("index " + index + " is outside 0 to " + (effects.size - 1)
                    + " (the chain has " + effects.size + " effects)");
        }
        return effects.get(index);
    }

    @Override
    public PostEffect find(String shaderId) {
        for (int i = 0; i < effects.size; i++) {
            PostEffect e = effects.get(i);
            if (e.shader().equals(shaderId)) {
                return e;
            }
        }
        return null;
    }

    @Override
    public PostEffect create(String shaderId) {
        return RenderAccess.hooks().newPostEffect(library.postShader(shaderId));
    }

    @Override
    public List<String> shaders() {
        return library.postShaders();
    }

    // ---- the frame ----

    /**
     * Chooses this frame's effects: the enabled ones whose shader supports the tier, in order. Re-points effects at
     * reloaded shader files first. Returns their number. Needs no GL.
     */
    int plan() {
        int s = library.stamp();
        if (s != stamp) {
            stamp = s;
            reload();
        }
        planned.clear();
        plannedEntries.clear();
        plannedPlaces.clear();
        for (int i = 0; environment != null && i < environment.effects().size; i++) {
            planOfEnvironment(i);
        }
        for (int i = 0; i < used.size; i++) {
            plan(used.get(i));
        }
        if (environment != null && environment.grades()) {
            if (grade == null) {
                grade = RenderAccess.hooks().newPostEffect(library.postShader(GRADE));
            }
            plan(grade);
        }
        planTone();
        pixelIndex = -1;
        for (int i = 0; i < plannedEntries.size; i++) {
            if (plannedEntries.get(i).file.id().equals(PIXELATE)) {
                pixelIndex = i;
                break;
            }
        }
        if (settings.fxaa && pixelIndex < 0) {
            planSmooth();
        }
        return planned.size;
    }

    /** Right after the tone mapping: other effects then work on smooth edges, and none is smoothed itself. */
    private void planSmooth() {
        for (int i = 0; i < plannedEntries.size; i++) {
            if (plannedEntries.get(i).file.id().equals(FXAA)) {
                return;   // the game has it where it wants it
            }
        }
        if (smooth == null) {
            smooth = RenderAccess.hooks().newPostEffect(library.postShader(FXAA));
        }
        while (plannedPlaces.size < planned.size) {
            plannedPlaces.add(-1);
        }
        planned.insert(toneIndex + 1, smooth);
        plannedEntries.insert(toneIndex + 1, library.postEntry(FXAA));
        plannedPlaces.insert(toneIndex + 1, -1);
    }

    private void planOfEnvironment(int i) {
        PostEffect e = environment.effects().get(i);
        int before = planned.size;
        try {
            plan(e);
        } catch (IllegalArgumentException | IllegalStateException ex) {   // its shader has gone since
            library.report("environment-post:" + e.shader(), "The environment's post effect '" + e.shader()
                    + "' is left out: " + ex.getMessage());
        }
        if (planned.size > before) {
            plannedPlaces.add(environment.entry(i));
        }
    }

    /** On bright targets the tone mapping comes after the effects for light and before all others (F3-153). */
    private void planTone() {
        toneIndex = -1;
        if (environment == null || !library.hdr() && !(library.has(RenderFeature.COLOR_TABLE)
                && environment.look.table != null && environment.look.v[EnvironmentStage.TABLE_SHARE] > 0f)) {
            return;   // without bright colours the curve is in each surface (F3-167): only the table comes at the end
        }
        if (tone == null) {
            tone = RenderAccess.hooks().newPostEffect(library.postShader(MaterialLibrary.TONE_SHADER));
        }
        while (plannedPlaces.size < planned.size) {
            plannedPlaces.add(-1);
        }
        int light = 0;
        for (int i = 0; i < planned.size; i++) {
            if (plannedEntries.get(i).file.hdr()) {
                planned.insert(light, planned.removeIndex(i));
                plannedEntries.insert(light, plannedEntries.removeIndex(i));
                plannedPlaces.insert(light, plannedPlaces.removeIndex(i));
                light++;
            }
        }
        planned.insert(light, tone);
        plannedEntries.insert(light, library.postEntry(MaterialLibrary.TONE_SHADER));
        plannedPlaces.insert(light, -1);
        toneIndex = light;
    }

    private void plan(PostEffect e) {
        if (!e.enabled || !settings.allows(e.shader())) {
            return;
        }
        ShaderEntry entry = library.postEntry(e.shader());
        if (entry != null) {
            planned.add(e);
            plannedEntries.add(entry);
        }
    }

    /** Lit fog that is laid over the picture (F3-167), or null; before {@link #begin}. */
    void setFog(ScreenFog fog) {
        this.fog = fog;
    }

    private ScreenFog fog;
    /** Its picture in this frame, until the tone mapping has laid it over; or null. */
    private Texture fogPicture;
    private Texture fogBehind;

    /** Draws the fog of the view, and lays it over the scene where no tone mapping does; returns the scene then. */
    private RenderTargets.Target fog(RenderTargets.Target scene) {
        fogPicture = null;
        if (fog == null || !fog.on() || scene.depthTexture == null) {
            return scene;
        }
        RenderTargets.Target small = targets.use(targets.fog, (scene.width + ScreenFog.SMALLER - 1) / ScreenFog.SMALLER,
                (scene.height + ScreenFog.SMALLER - 1) / ScreenFog.SMALLER);
        small.begin();
        if (!fog.draw(scene.depthTexture)) {
            return scene;
        }
        drawsLastFrame++;
        if (toneIndex >= 0 && chosen()[toneIndex] != null) {
            fogPicture = small.color;
            fogBehind = scene.depthTexture;
            return scene;
        }
        RenderTargets.Target with = targets.use(targets.fogged, scene.width, scene.height);
        with.begin();
        drawsLastFrame++;
        return fog.over(scene.color, small.color, scene.depthTexture) ? with : scene;
    }

    /** Gives the environment's grading this frame's numbers. */
    private void setGrade() {
        float[] v = environment.look.v;
        grade.set("exposure", v[EnvironmentStage.EXPOSURE]).set("contrast", v[EnvironmentStage.CONTRAST])
                .set("saturation", v[EnvironmentStage.SATURATION])
                .set("tint", environment.screen(EnvironmentStage.TINT, tint));
    }

    /** Gives the tone mapping this frame's numbers. */
    private void setTone() {
        float[] v = environment.look.v;
        String table = environment.look.table;
        float share = library.has(RenderFeature.COLOR_TABLE) ? v[EnvironmentStage.TABLE_SHARE] : 0f;
        if (table != null && share > 0f) {
            Texture t = library.texture(table);
            if (t == null || t.getWidth() != 1024 || t.getHeight() != 32) {
                share = 0f;
                library.report("tone-table:" + table, "The table of colours '" + table + "' is left out: "
                        + (t == null ? "it is not loaded" : "it must be 1024 x 32 pixels, not " + t.getWidth() + " x "
                        + t.getHeight()));
            } else if (low()) {
                t.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);   // two reads, not eight
            }
        }
        boolean curve = library.hdr() && library.has(RenderFeature.TONE_MAPPING);
        tone.set("neutral", curve ? v[EnvironmentStage.NEUTRAL] : 0f)
                .set("filmic", curve ? v[EnvironmentStage.FILMIC] : 0f)
                .set("tableShare", share);
        ParamTable values = RenderAccess.hooks().table(tone);
        if (share > 0f) {
            values.setTexture("table", table);
        } else {
            values.remove("table");
        }
    }

    /** Finds the exposure by itself (F3-153), on the graphics card: nothing is read back, so nothing waits. */
    private Texture adapt(RenderTargets.Target scene, float delta) {
        float[] v = environment.look.v;
        if (v[EnvironmentStage.AUTOMATIC] <= 0f || !library.hdr()) {
            return null;
        }
        ShaderEntry entry = plannedEntries.get(toneIndex);
        Program measure = internal(measurePrograms, entry, "ember/measure.frag");
        Program adapt = internal(adaptPrograms, entry, "ember/adapt.frag");
        if (measure.program == null || adapt.program == null) {
            return null;
        }
        RenderTargets.Target last = adaptedFirst ? targets.adaptedB : targets.adaptedA;
        RenderTargets.Target next = adaptedFirst ? targets.adaptedA : targets.adaptedB;
        boolean first = !last.exists();   // nothing to come from: at once
        targets.use(last, 1, 1);
        targets.use(targets.measured, MEASURED, MEASURED).begin();
        draw(measure, null, scene.color, null, null, 1f / scene.width, 1f / scene.height, 0f, 0f);
        targets.use(next, 1, 1).begin();
        adapted = first ? null : last.color;
        ShaderProgram s = adapt.program;
        s.bind();
        s.setUniformf(adapt.adaptRange, v[EnvironmentStage.AUTO_MIN], v[EnvironmentStage.AUTO_MAX],
                first ? 100f : v[EnvironmentStage.TO_BRIGHT] * delta, first ? 100f : v[EnvironmentStage.TO_DARK] * delta);
        draw(adapt, null, targets.measured.color, null, null, 1f / MEASURED, 1f / MEASURED, 0f, 0f);
        adaptedFirst = !adaptedFirst;
        return next.color;
    }

    /** The bright light in five sizes, each half of the one before, added up (F3-153). */
    private Texture bloom(PostEffect effect, ShaderEntry entry, Texture input, int width, int height) {
        Program bright = internal(brightPrograms, entry, "ember/glow_bright.frag");
        Program down = internal(downPrograms, entry, "ember/bloom_down.frag");
        Program up = internal(upPrograms, entry, "ember/bloom_up.frag");
        if (bright.program == null || down.program == null || up.program == null) {
            return targets.white();
        }
        Texture from = input;
        int w = width;
        int h = height;
        for (int i = 0; i < targets.bloom.length; i++) {
            int part = i == 0 && low() ? 4 : 2;   // a phone begins with a quarter, as without bright colours
            RenderTargets.Target to = targets.use(targets.bloom[i], (w + part - 1) / part, (h + part - 1) / part);
            to.begin();
            draw(i == 0 ? bright : down, effect, from, null, null, part / 2 / (float) w, part / 2 / (float) h, 0f, 0f);
            from = to.color;
            w = to.width;
            h = to.height;
        }
        float radius = paramFloat(effect, entry.file, "radius", 1f);
        GL20 gl = Gdx.gl;
        gl.glEnable(GL20.GL_BLEND);
        gl.glBlendFunc(GL20.GL_ONE, GL20.GL_ONE);
        for (int i = targets.bloom.length - 1; i > 0; i--) {
            RenderTargets.Target small = targets.bloom[i];
            targets.bloom[i - 1].begin();
            draw(up, effect, small.color, null, null, 1f / small.width, 1f / small.height, radius / small.width,
                    radius / small.height);
        }
        gl.glDisable(GL20.GL_BLEND);
        return targets.bloom[0].color;
    }

    /** The effects {@link #plan()} chose (tests). */
    Array<PostEffect> planned() {
        return planned;
    }

    float renderScale() {
        return renderScale;
    }

    void setRenderScale(float scale) {
        if (!(scale >= 0.25f && scale <= 1f)) {
            throw new IllegalArgumentException("renderScale must be from 0.25 to 1 (was " + scale + ")");
        }
        renderScale = scale;
    }

    /** A window size at the render scale, at least 1. */
    static int scaledSize(int windowSize, float scale) {
        return Math.max(1, Math.round(windowSize * scale));
    }

    /**
     * Start of a frame: when an effect will run, binds the scene target at the window size, clears it and returns
     * true; otherwise leaves the window bound and returns false.
     */
    public boolean begin(int width, int height, Color clearColor) {
        return begin(width, height, clearColor, false);
    }

    /**
     * As above; {@code sceneDepth} (F3-016) asks for the scene target even with no effect on, because a model reads
     * the scene depth: {@link #finish} then copies the scene to the window.
     */
    public boolean begin(int width, int height, Color clearColor, boolean sceneDepth) {
        int effects = plan();
        active = effects > 0 || settings.samples > 1 && settings.textures != null || sceneDepth || renderScale < 1f
                || fog != null && fog.wanted();
        multi = null;
        depthCopied = false;
        sceneWidth = width;
        sceneHeight = height;
        if (!active) {
            return false;
        }
        if (pixelIndex >= 0) {
            int pixel = pixelSize();
            sceneWidth = lowSize(width, pixel);
            sceneHeight = lowSize(height, pixel);
        } else {
            sceneWidth = scaledSize(width, renderScale);
            sceneHeight = scaledSize(height, renderScale);
        }
        if (targets != null && targets.bright != library.hdr()) {   // turned on or off (F3-167)
            targets.dispose();
            targets = null;
        }
        if (targets == null) {
            targets = new RenderTargets(library.hdr(), low());
        }
        targets.use(targets.scene, sceneWidth, sceneHeight);
        multi = pixelIndex >= 0 ? null : targets.multi(settings.samples, settings.textures);   // no soft large pixels
        bindScene();
        GL20 gl = Gdx.gl;
        gl.glClearColor(clearColor.r, clearColor.g, clearColor.b, clearColor.a);
        gl.glDepthMask(true);
        gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
        return true;
    }

    /** Where {@link #finish} draws to; the window's lower left corner until this is called. */
    void setOutput(FrameBuffer out, int x, int y) {
        this.out = out;
        this.outX = x;
        this.outY = y;
    }

    /** Binds the scene target again (after the shadow pass, whose frame buffer binds the window when it ends). */
    public void rebind() {
        if (active) {
            bindScene();
        }
    }

    private void bindScene() {
        if (multi != null) {
            multi.begin();
        } else {
            targets.scene.begin();
        }
    }

    /** What the world is drawn into. */
    private int sceneHandle() {
        return multi != null ? multi.framebuffer : targets.scene.buffer.getFramebufferHandle();
    }

    /** Makes one colour and one depth of the samples of each pixel (F3-158). */
    private void resolve() {
        RenderTargets.Target scene = targets.scene;
        int to = scene.buffer.getFramebufferHandle();
        multi.copy(to, GL20.GL_DEPTH_BUFFER_BIT);
        Program p = toneIndex < 0 || !library.hdr() ? null
                : internal(resolvePrograms, plannedEntries.get(toneIndex), "ember/resolve.frag");
        if (p == null || p.program == null) {
            multi.copy(to, GL20.GL_COLOR_BUFFER_BIT);
            return;
        }
        scene.begin();
        ShaderProgram s = p.program;
        s.bind();
        Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
        Gdx.gl.glBindTexture(Multisampled.TEXTURE, multi.texture);
        s.setUniformi("u_emberMulti", 0);
        s.setUniformi("u_emberMultiCount", multi.samples);
        RenderTargets.Target last = adaptedFirst ? targets.adaptedB : targets.adaptedA;   // this frame's comes later
        setExposure(p, environment.look.v[EnvironmentStage.AUTOMATIC] > 0f && last.exists() ? last.color : null);
        triangle.render(s, GL20.GL_TRIANGLES);
        drawsLastFrame++;
        Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
        Gdx.gl.glBindTexture(Multisampled.TEXTURE, 0);
    }

    /** Whether {@link #sceneDepth} can give a picture this frame; makes none, as it is too early for one (F3-074). */
    public boolean hasSceneDepth() {
        return active && targets != null && targets.scene.depthTexture != null;
    }

    /**
     * The scene depth for {@code sceneDepth} shaders (F3-016): at the first call of a frame, copies the scene target's
     * depth into the depth copy target and binds the scene target again. Null when this frame has no scene target or
     * the driver gave it no depth texture. Called from inside the world pass's colour draws.
     */
    public Texture sceneDepth() {
        if (!active || targets == null || targets.scene.depthTexture == null) {
            return null;
        }
        RenderTargets.Target copy = targets.depthCopy;
        if (!depthCopied) {
            RenderTargets.Target scene = targets.scene;
            targets.use(copy, scene.width, scene.height);
            if (copy.depthTexture == null) {
                return null;   // the driver refused a depth texture for the copy
            }
            GL30 gl = Gdx.gl30;
            gl.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, sceneHandle());
            gl.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, copy.buffer.getFramebufferHandle());
            gl.glBlitFramebuffer(0, 0, scene.width, scene.height, 0, 0, copy.width, copy.height,
                    GL20.GL_DEPTH_BUFFER_BIT, GL20.GL_NEAREST);
            gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, sceneHandle());
            depthCopied = true;
        }
        return copy.depthTexture;
    }

    /**
     * The width the world pass draws at this frame: the window's, or the window's divided by the pixel size while
     * {@code ember.pixelate} is planned (the world is drawn at low resolution and scaled up with hard pixels).
     */
    public int sceneWidth() {
        return sceneWidth;
    }

    /** The height the world pass draws at this frame; see {@link #sceneWidth()}. */
    public int sceneHeight() {
        return sceneHeight;
    }

    /** This frame's pixelate block size in window pixels (whole, at least 1). */
    private int pixelSize() {
        ShaderEntry entry = plannedEntries.get(pixelIndex);
        return Math.max(1, Math.round(paramFloat(planned.get(pixelIndex), entry.file, "pixelSize", 4f)));
    }

    /** A window size divided by the pixel size, rounded up (whole blocks cover the window). */
    static int lowSize(int windowSize, int pixelSize) {
        return Math.max(1, (windowSize + pixelSize - 1) / pixelSize);
    }

    /** The planned pixelate effect's index, or -1 (tests). */
    int pixelIndex() {
        return pixelIndex;
    }

    /** Whether this frame draws into the scene target. */
    public boolean active() {
        return active;
    }

    /** Full-screen draws of the last frame (tests, debug). */
    public int drawsLastFrame() {
        return drawsLastFrame;
    }

    /** Render targets that exist (tests, debug). */
    int targetCount() {
        return targets == null ? 0 : targets.count();
    }

    /**
     * End of the world pass: draws the planned effects, the last into the window, and leaves the window bound with
     * its viewport. Does nothing when {@link #begin} returned false.
     */
    public void finish(float delta, float near, float far, int width, int height) {
        drawsLastFrame = 0;
        if (!active) {
            if (targets != null) {
                targets.endFrame();
            }
            return;
        }
        active = false;
        if (planned.size > 0 && planned.peek() == grade) {
            setGrade();
        }
        frame.advance(delta, width, height, near, far);
        GL20 gl = Gdx.gl;
        gl.glDisable(GL20.GL_DEPTH_TEST);
        gl.glDisable(GL20.GL_BLEND);
        gl.glDisable(GL20.GL_CULL_FACE);
        gl.glDepthMask(false);
        if (triangle == null) {
            triangle = new Mesh(true, 3, 0, new VertexAttribute(VertexAttributes.Usage.Position, 2, "a_position"));
            triangle.setVertices(new float[] {-1f, -1f, 3f, -1f, -1f, 3f});
        }
        RenderTargets.Target scene = targets.scene;
        if (multi != null) {
            resolve();
            multi = null;
        }
        adapted = null;
        if (toneIndex >= 0) {
            setTone();
            adapted = adapt(scene, delta);
        }
        Texture depth = scene.depthTexture != null ? scene.depthTexture : targets.white();
        RenderTargets.Target shown = fog(scene);
        Texture input = shown.color;
        int last = -1;
        Program[] chosen = chosen();
        for (int i = 0; i < planned.size; i++) {
            if (chosen[i] != null) {
                last = i;
            }
        }
        if (last < 0) {
            blit(shown, width, height);   // no effect on, or every one failed: show the scene as it is
        }
        int pass = 0;
        int inputWidth = scene.width;
        int inputHeight = scene.height;
        boolean measuring = environment != null && environment.measuring() && plannedPlaces.size > 0
                && Gdx.app.getType() == Application.ApplicationType.Desktop;
        if (measuring) {
            times = times == null ? new GpuTimes() : times;
            measuring = times.begin(environment);
        }
        for (int i = 0; i <= last; i++) {
            Program p = chosen[i];
            if (p == null) {
                continue;
            }
            boolean measured = measuring && i < plannedPlaces.size && times.start(plannedPlaces.get(i));
            PostEffect effect = planned.get(i);
            ShaderEntry entry = plannedEntries.get(i);
            // effects before pixelate run at the scene's low resolution; pixelate scales up to the window
            boolean low = i < pixelIndex;
            int outWidth = low ? scene.width : width;
            int outHeight = low ? scene.height : height;
            Texture glow = null;
            if (p != errorProgram && entry.file.id().equals(GLOW)) {
                glow = library.hdr() && i < toneIndex ? bloom(effect, entry, input, inputWidth, inputHeight)
                        : glow(effect, entry, input, inputWidth, inputHeight);
            } else if (p != errorProgram && entry.file.id().equals(FOCUS)) {
                glow = unsharp(effect, entry, input, depth, inputWidth, inputHeight);
            }
            RenderTargets.Target to = null;
            if (i == last && out == null) {
                FrameBuffer.unbind();
                gl.glViewport(outX, outY, width, height);
            } else {
                to = library.hdr() && i < toneIndex ? (pass % 2 == 0 ? targets.brightA : targets.brightB) : low ? (pass % 2 == 0 ? targets.lowA : targets.lowB)
                        : (pass % 2 == 0 ? targets.pingA : targets.pingB);
                targets.use(to, outWidth, outHeight).begin();
            }
            boolean upscale = i == pixelIndex && p != errorProgram;
            if (upscale) {
                input.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);   // hard pixels
            }
            draw(p, p == errorProgram ? null : effect, input, depth, glow, 1f / inputWidth, 1f / inputHeight, 0f,
                    0f);
            if (upscale) {
                input.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            }
            if (i == last && to != null) {
                blit(to, width, height);
            } else if (to != null) {
                input = to.color;
                inputWidth = outWidth;
                inputHeight = outHeight;
            }
            if (measured) {
                times.stop();
            }
            pass++;
        }
        gl.glActiveTexture(GL20.GL_TEXTURE0);   // SpriteBatch binds to the active unit
        gl.glDepthMask(true);
        targets.endFrame();
    }

    @Override
    public void dispose() {
        disposePrograms();
        if (targets != null) {
            targets.dispose();
            targets = null;
        }
        if (times != null) {
            times.dispose();
            times = null;
        }
        if (triangle != null) {
            triangle.dispose();
            triangle = null;
        }
    }

    // ---- internals ----

    private Program[] chosenPrograms = new Program[8];

    /** The program of each planned effect: its own, the error program (dev runs) or null (skipped). */
    private Program[] chosen() {
        if (chosenPrograms.length < planned.size) {
            chosenPrograms = new Program[planned.size * 2];
        }
        for (int i = 0; i < planned.size; i++) {
            ShaderEntry entry = plannedEntries.get(i);
            Program p = program(programs, entry, entry.vertex, entry.fragment, entry.problem, entry.file.id());
            if (p.program == null) {
                p = library.devMode() ? error() : null;
            }
            chosenPrograms[i] = p;
        }
        return chosenPrograms;
    }

    /** Runs glow's bright and blur steps into its small targets; returns the blurred texture. */
    private Texture glow(PostEffect effect, ShaderEntry entry, Texture input, int width, int height) {
        Program bright = internal(brightPrograms, entry, "ember/glow_bright.frag");
        Program blur = internal(blurPrograms, entry, "ember/blur.frag");
        if (bright.program == null || blur.program == null) {
            return targets.white();
        }
        int w = RenderTargets.glowSize(library.tier(), width);
        int h = RenderTargets.glowSize(library.tier(), height);
        RenderTargets.Target a = targets.use(targets.glowA, w, h);
        RenderTargets.Target b = targets.use(targets.glowB, w, h);
        float radius = paramFloat(effect, entry.file, "radius", 1f);
        a.begin();
        draw(bright, effect, input, null, null, 1f / width, 1f / height, 0f, 0f);
        for (int pass = 1; pass <= 2; pass++) {
            float r = radius * pass;
            b.begin();
            draw(blur, effect, a.color, null, null, 1f / w, 1f / h, r / w, 0f);
            a.begin();
            draw(blur, effect, b.color, null, null, 1f / w, 1f / h, 0f, r / h);
        }
        return a.color;
    }

    /** The picture as the lens spreads it, at half size (F3-158). */
    private Texture unsharp(PostEffect effect, ShaderEntry entry, Texture input, Texture depth, int width, int height) {
        Program half = internal(halfPrograms, entry, "ember/focus_half.frag");
        Program spread = internal(spreadPrograms, entry, "ember/focus_spread.frag");
        if (half.program == null || spread.program == null) {
            return input;
        }
        int w = (width + 1) / 2;
        int h = (height + 1) / 2;
        targets.use(targets.unsharpA, w, h).begin();
        draw(half, effect, input, depth, null, 1f / width, 1f / height, 0f, 0f);
        targets.use(targets.unsharpB, w, h).begin();
        draw(spread, effect, targets.unsharpA.color, null, null, 1f / w, 1f / h, 0f, 0f);
        return targets.unsharpB.color;
    }

    private void setExposure(Program p, Texture adapted) {
        if (p.adapted >= 0) {
            (adapted != null ? adapted : targets.white()).bind(UNIT_ADAPTED);
            p.program.setUniformi(p.adapted, UNIT_ADAPTED);
        }
        if (p.stops >= 0) {
            float[] v = environment.look.v;
            // without bright colours the stops are in the light itself
            p.program.setUniformf(p.stops, library.hdr() ? v[EnvironmentStage.STOPS] : 0f);
            p.program.setUniformf(p.autoShare, adapted == null ? 0f : v[EnvironmentStage.AUTOMATIC]);
        }
    }

    private void draw(Program p, PostEffect effect, Texture source, Texture depth, Texture glow, float texelX,
            float texelY, float blurX, float blurY) {
        ShaderProgram s = p.program;
        s.bind();
        source.bind(UNIT_SOURCE);
        s.setUniformi(p.source, UNIT_SOURCE);
        if (p.depth >= 0) {
            (depth != null ? depth : targets.white()).bind(UNIT_DEPTH);
            s.setUniformi(p.depth, UNIT_DEPTH);
        }
        if (p.glow >= 0) {
            (glow != null ? glow : targets.white()).bind(UNIT_GLOW);
            s.setUniformi(p.glow, UNIT_GLOW);
        }
        setExposure(p, adapted);
        if (p.fogOver >= 0) {
            if (fogPicture != null) {
                fog.laid(s, fogPicture, fogBehind, UNIT_FOG);
            } else {
                targets.white().bind(UNIT_FOG);
                s.setUniformi(p.fogPicture, UNIT_FOG);
                s.setUniformi(p.fogBehind, UNIT_FOG);
                s.setUniformf(p.fogOver, 0f, 0f, 0f, 0f);
            }
        }
        if (p.back >= 0) {
            s.setUniformMatrix(p.back, motion.back);
        }
        if (p.shutter >= 0) {
            s.setUniformf(p.shutter, motion.shutter);
        }
        s.setUniformf(p.texelSize, texelX, texelY);
        s.setUniformf(p.blurStep, blurX, blurY);
        s.setUniformf(p.time, frame.time);
        s.setUniformf(p.deltaTime, frame.delta);
        s.setUniformf(p.screenSize, frame.screenWidth, frame.screenHeight);
        s.setUniformf(p.cameraNearFar, frame.near, frame.far);
        if (effect != null && p.entry != null) {
            setParams(p, effect);
        }
        triangle.render(s, GL20.GL_TRIANGLES);
        drawsLastFrame++;
    }

    private void setParams(Program p, PostEffect effect) {
        ParamTable table = RenderAccess.hooks().table(effect);
        List<Param> params = p.entry.file.params();
        int unit = UNIT_PARAMS;
        for (int i = 0; i < params.size(); i++) {
            int location = p.params[i];
            if (location < 0) {
                continue;   // declared but unused: the driver removed it
            }
            Param param = params.get(i);
            int slot = table.find(param.name());
            if (slot >= 0 && !table.fits(slot, param.type())) {
                slot = -1;   // PostEffect.set checks types; a reloaded shader may have changed one
            }
            if (param.type() == ParamType.TEXTURE) {
                String id = slot >= 0 ? table.texture(slot) : param.texture();
                Texture texture = id == null ? null : library.texture(id);
                (texture != null ? texture : targets.white()).bind(unit);
                p.program.setUniformi(location, unit);
                unit++;
                continue;
            }
            float x;
            float y;
            float z;
            float w;
            if (slot >= 0) {
                x = table.value(slot, 0);
                y = table.value(slot, 1);
                z = table.value(slot, 2);
                w = param.type() == ParamType.COLOR && table.count(slot) == 3 ? 1f : table.value(slot, 3);
            } else {
                float[] v = param.value();
                x = v[0];
                y = v[1];
                z = v[2];
                w = v[3];
            }
            switch (param.type()) {
                case FLOAT -> p.program.setUniformf(location, x);
                case VEC2 -> p.program.setUniformf(location, x, y);
                case VEC3 -> p.program.setUniformf(location, x, y, z);
                case VEC4, COLOR -> p.program.setUniformf(location, x, y, z, w);
                case INT, BOOL -> p.program.setUniformi(location, Math.round(x));
                case TEXTURE -> { }
            }
        }
    }

    private static float paramFloat(PostEffect effect, ShaderFile file, String name, float fallback) {
        ParamTable table = RenderAccess.hooks().table(effect);
        int slot = table.find(name);
        if (slot >= 0) {
            return table.value(slot, 0);
        }
        Param p = file.param(name);
        return p != null ? p.value()[0] : fallback;
    }

    /** Glow's bright or blur step, assembled with glow's parameters so it can read them. */
    private Program internal(Map<ShaderEntry, Program> cache, ShaderEntry entry, String fragmentId) {
        Program p = cache.get(entry);
        if (p != null) {
            return p;
        }
        GlslAssembler.Result vs = null;
        GlslAssembler.Result fs = null;
        String problem = null;
        try {
            vs = GlslAssembler.assemble(GlslAssembler.header(true, entry.file.params(), true), "ember/post.vert",
                    library::glsl);
            fs = GlslAssembler.assemble(GlslAssembler.header(false, entry.file.params(), true), fragmentId,
                    library::glsl);
        } catch (GlslAssembler.AssemblyException e) {
            problem = e.getMessage();
        }
        p = compile(entry, vs, fs, problem, fragmentId);
        cache.put(entry, p);
        return p;
    }

    private Program error() {
        if (errorProgram == null) {
            GlslAssembler.Result vs = GlslAssembler.assemble(GlslAssembler.header(true, List.of(), true),
                    "ember/post.vert", library::glsl);
            GlslAssembler.Result fs = GlslAssembler.assemble(GlslAssembler.header(false, List.of(), true),
                    "ember/post_error.frag", library::glsl);
            errorProgram = compile(null, vs, fs, null, "ember/post_error.frag");
            if (errorProgram.program == null) {
                throw new IllegalStateException("The post error shader does not compile: " + errorProgram.problem);
            }
        }
        return errorProgram;
    }

    private Program program(Map<ShaderEntry, Program> cache, ShaderEntry entry, GlslAssembler.Result vs,
            GlslAssembler.Result fs, String problem, String name) {
        Program p = cache.get(entry);
        if (p == null) {
            p = compile(entry, vs, fs, problem, name);
            cache.put(entry, p);
        }
        return p;
    }

    private Program compile(ShaderEntry entry, GlslAssembler.Result vs, GlslAssembler.Result fs, String problem,
            String name) {
        if (problem == null) {
            String prefix = Glsl.versionPrefix() + (low() ? "#define EMBER_LOW_POLY\n" : "") + (entry != null && entry.file.hdr() && library.hdr()
                    ? MaterialLibrary.HDR_DEFINE : "");
            ShaderProgram program = new ShaderProgram(prefix + vs.text, prefix + fs.text);
            if (program.isCompiled()) {
                if (library.devMode()) {
                    LOG.info("Compiled post shader '" + name + "'");
                }
                return new Program(entry, program, null);
            }
            problem = GlslAssembler.mapLog(program.getLog(), GlslAssembler.lineCount(prefix), vs, fs);
            program.dispose();
        }
        String message = "Post shader '" + name + "' failed: " + problem + (library.devMode()
                ? " (drawn with the error look)" : " (skipped)");
        library.report("post-compile:" + name + ":" + System.identityHashCode(entry), message);
        return new Program(entry, null, problem);
    }

    private void blit(RenderTargets.Target scene, int width, int height) {
        GL30 gl = Gdx.gl30;
        if (out == null) {
            FrameBuffer.unbind();
        } else {
            out.bind();
        }
        gl.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, scene.buffer.getFramebufferHandle());
        // A view's texture is turned over: textures from files begin with the picture's upper edge, and so does it.
        gl.glBlitFramebuffer(0, 0, scene.width, scene.height, outX, out == null ? outY : height, outX + width,
                out == null ? outY + height : 0, GL20.GL_COLOR_BUFFER_BIT,
                scene.width == width && scene.height == height ? GL20.GL_NEAREST : GL20.GL_LINEAR);
        FrameBuffer.unbind();
        gl.glViewport(outX, outY, width, height);
    }

    /** After a hot reload: points effects at their new shader files and drops the compiled programs. */
    private void reload() {
        disposePrograms();
        for (int i = 0; i < effects.size; i++) {
            reload(effects.get(i));
        }
        if (grade != null) {
            reload(grade);
        }
        if (tone != null) {
            reload(tone);
        }
        if (smooth != null) {
            reload(smooth);
        }
    }

    private void reload(PostEffect e) {
        try {
            RenderAccess.hooks().setShader(e, library.postShader(e.shader()));
        } catch (RuntimeException ex) {
            LOG.error("Post effect keeps its old shader '" + e.shader() + "': " + ex.getMessage());
        }
    }

    private void disposePrograms() {
        for (Map<ShaderEntry, Program> cache : List.of(programs, brightPrograms, blurPrograms, downPrograms,
                upPrograms, measurePrograms, adaptPrograms, halfPrograms, spreadPrograms, resolvePrograms)) {
            for (Program p : cache.values()) {
                if (p.program != null) {
                    p.program.dispose();
                }
            }
            cache.clear();
        }
    }
}
