package dev.ember3d.render.internal;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Disposable;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Environments;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.GraphicsSettings;
import dev.ember3d.render.GroundShade;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.Materials;
import dev.ember3d.render.Picking;
import dev.ember3d.render.PostEffects;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.RenderFeature;
import dev.ember3d.render.RenderViews;
import dev.ember3d.render.Renderer;
import dev.ember3d.render.SeeThroughWindow;
import dev.ember3d.render.SkyLight;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The Phase 0 renderer (F3-004): updates the world camera, sets the viewport and clears colour and depth every frame.
 * It also owns the screen-space batch that the UI, transitions, touch controls and the debug panel draw with. Phase 1
 * draws the world between {@link #beginFrame()} and {@link #endFrame(float)}.
 */
public final class GdxRenderer implements Renderer, Disposable {

    /** Default vertical field of view, in degrees. */
    public static final float FIELD_OF_VIEW = 60f;
    /** Default near plane, in metres. */
    public static final float NEAR = 0.1f;
    /** Default far plane, in metres. */
    public static final float FAR = 1000f;

    private static final Log LOG = Log.get("render");
    /** Lets {@code sceneDepth} shaders read the depth buffer without a copy (F3-016); most phone GPUs have it. */
    static final String DEPTH_FETCH = "GL_ARM_shader_framebuffer_fetch_depth_stencil";
    /** OpenGL ES before 3.2 draws into colours above white only with it (F3-167). */
    private static final String FLOAT_TARGETS = "GL_EXT_color_buffer_float";

    private final QualityTier tier;
    private final Color clearColor;
    private final Lighting lighting = new Lighting();
    private final WorldCamera camera;
    private final Batch batch;
    private final MaterialLibrary materials;
    private final PostChain post;
    private final PostSettings postSettings = new PostSettings();
    private final EngineViews views;
    /** The view the shared work of this frame is done for (F3-123), and the one that is drawn now. */
    private EngineView lead;
    private EngineView current;
    private final com.badlogic.gdx.utils.Array<PassView> others = new com.badlogic.gdx.utils.Array<>(true, 8);
    private boolean worldDrawn;
    private java.util.function.Consumer<Boolean> wireframe;
    private final Matrix4 turned = new Matrix4();
    private final EnvironmentStage environment;
    private AirSink air;
    private final Runnable rebindScene;
    private final SeeThroughWindow window;
    private final ShadePicture groundShade = new ShadePicture();
    private WorldPass worldPass;
    private int nearLayer = -1;
    private float nearFieldOfView = 55f;
    /** One per level, made when first used, so that a game's changes stay with their level (F3-083). */
    private final Map<GraphicsLevel, GraphicsSettings> settings = new EnumMap<>(GraphicsLevel.class);
    private GraphicsLevel level;
    private boolean smoothSeeThrough;
    private int shadowMapSize;
    private boolean viewCulling = true;
    private int mostLights = LightBlocks.MOST;
    private int litFog = 3;
    private int occlusion = 2;
    private int cascades = 4;
    private int spotShadows;
    private int pointShadows;
    /** What the game asks for, what this device can, and what is drawn of it (F3-167). */
    private final Set<RenderFeature> asked = EnumSet.noneOf(RenderFeature.class);
    private final Set<RenderFeature> able = EnumSet.allOf(RenderFeature.class);
    private final Set<RenderFeature> features = EnumSet.noneOf(RenderFeature.class);
    private boolean featuresChanged;
    private final SkyLight skyLight = new SkyLight();
    private boolean instancedShadows;
    private boolean unitShadows;
    private ModelAnimator animator;
    private final DecalPool decals = new DecalPool();
    private final java.util.List<BillboardSource> billboards = new java.util.ArrayList<>(2);
    private final ModelPicker picker = new ModelPicker();
    private int screenWidth = 1;
    private int screenHeight = 1;
    private int insetLeft;
    private int insetTop;
    private int insetRight;
    private int insetBottom;

    /**
     * For the engine and tests: a renderer drawing its overlays with {@code batch}. Call {@link #resize} before the
     * first frame.
     */
    public GdxRenderer(QualityTier tier, Color background, Batch batch) {
        this.tier = Objects.requireNonNull(tier, "tier");
        this.clearColor = new Color(Objects.requireNonNull(background, "background"));
        this.batch = Objects.requireNonNull(batch, "batch");
        this.materials = new MaterialLibrary(tier, false);
        this.window = new SeeThroughWindow(() -> smoothSeeThrough);
        this.environment = new EnvironmentStage(lighting, clearColor, materials::assets, materials::devMode);
        environment.setPostShaders(materials::postShader, tier);
        environment.setFeatures(materials::has);
        this.post = new PostChain(materials);
        post.setEnvironment(environment);
        post.setSettings(postSettings);
        this.rebindScene = () -> current.post().rebind();
        this.camera = new WorldCamera(FIELD_OF_VIEW);
        camera.near = NEAR;
        camera.far = FAR;
        camera.position.set(0f, 5f, -10f);
        camera.lookAt(0f, 0f, 0f);
        camera.update();
        this.views = new EngineViews(camera, post, materials, environment, window, () -> smoothSeeThrough);
        this.lead = views.main();
        this.current = lead;
        setGraphicsLevel(GraphicsLevel.HIGH);   // until the engine sets the config's or the device's
    }

    /**
     * The engine's renderer sized to the window, or null without OpenGL (headless backends).
     *
     * @throws IllegalStateException if the context is older than OpenGL 3.3 / OpenGL ES 3.0 (F3-005)
     */
    public static GdxRenderer create(QualityTier tier, Color background) {
        if (Gdx.gl == null) {
            return null;
        }
        checkOpenGl();
        GdxRenderer renderer = new GdxRenderer(tier, background, new SpriteBatch());
        renderer.materials.setDepthFetch(Gdx.graphics.supportsExtension(DEPTH_FETCH));
        LOG.info("Scene depth for materials: " + (renderer.materials.depthFetch() ? "read in place (" + DEPTH_FETCH
                + ")" : "copied before transparent draws"));
        if (tier == QualityTier.LOW_POLY && !floatTargets()) {
            renderer.unable(RenderFeature.BRIGHT_TARGET);
            renderer.unable(RenderFeature.SKY_LIGHT);
        }
        renderer.resize(Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        return renderer;
    }

    /** Whether pictures with colours above white can be drawn into: OpenGL ES has it for sure from 3.2 on. */
    private static boolean floatTargets() {
        if (Gdx.app.getType() != Application.ApplicationType.Android) {
            return true;
        }
        com.badlogic.gdx.graphics.glutils.GLVersion v = Gdx.graphics.getGLVersion();
        return v != null && v.isVersionEqualToOrHigher(3, 2) || Gdx.graphics.supportsExtension(FLOAT_TARGETS);
    }

    /** This device cannot draw a part (F3-167): games go without it. */
    void unable(RenderFeature feature) {
        able.remove(feature);
        chooseFeatures();
    }

    /** What the game asks for (F3-167), from {@code EngineConfig.features}. */
    public void setFeatures(Set<RenderFeature> wanted) {
        asked.clear();
        asked.addAll(wanted);
        chooseFeatures();
        if (tier == QualityTier.LOW_POLY && !able.containsAll(asked)) {
            Set<RenderFeature> without = EnumSet.copyOf(asked);
            without.removeAll(able);
            LOG.info("This device draws without " + without);
        }
    }

    @Override
    public boolean has(RenderFeature feature) {
        Objects.requireNonNull(feature, "feature");
        GraphicsSettings s = graphics();
        boolean on = tier != QualityTier.LOW_POLY || features.contains(feature);
        return on && switch (feature) {
            case LIT_FOG -> s.litFog > 0;
            case MANY_LIGHTS -> s.mostLights > 0;
            case LAMP_SHADOWS -> s.spotShadows > 0 || s.pointShadows > 0;
            default -> true;
        };
    }

    /** Works out what is drawn of the parts; what depends on them is made anew before the next frame. */
    private void chooseFeatures() {
        if (tier != QualityTier.LOW_POLY) {
            return;
        }
        Set<RenderFeature> next = EnumSet.copyOf(asked);
        next.retainAll(able);
        next.retainAll(graphics().features);
        if (!next.equals(features)) {
            features.clear();
            features.addAll(next);
            featuresChanged = true;
        }
    }

    /** Between two frames, as a game may turn a part off in the middle of one. */
    private void applyFeatures() {
        if (!featuresChanged) {
            return;
        }
        featuresChanged = false;
        materials.setFeatures(features);
        if (worldPass != null) {
            worldPass.dispose();
            worldPass = null;
            worldPass();
        }
    }

    /**
     * Logs the GL version, vendor and renderer, and fails when libGDX fell back to OpenGL 2.0 because it could not
     * create a 3.x context (F3-005). Needs {@code Gdx.gl}.
     */
    static void checkOpenGl() {
        GL20 gl = Gdx.gl;
        String version = gl.glGetString(GL20.GL_VERSION);
        String vendor = gl.glGetString(GL20.GL_VENDOR);
        String device = gl.glGetString(GL20.GL_RENDERER);
        if (Gdx.gl30 == null) {
            throw new IllegalStateException("Ember3D needs OpenGL 3.3 (desktop) or OpenGL ES 3.0 (Android); this "
                    + "device offers only OpenGL 2.0 (driver: " + version + ", " + vendor + ", " + device + "). "
                    + "On desktop, call DesktopGraphics.configure(window, config) in the launcher, and update the "
                    + "graphics driver if that does not help.");
        }
        LOG.info("OpenGL " + version + " | " + vendor + " | " + device);
    }

    /** Sets the window size in back-buffer pixels; the camera's aspect ratio follows it. */
    public void resize(int width, int height) {
        screenWidth = Math.max(1, width);
        screenHeight = Math.max(1, height);
        views.resize(screenWidth, screenHeight);
        views.main().updateCamera();
    }

    @Override
    public RenderViews views() {
        return views;
    }

    /** Lets pixels have several samples, where the platform can (F3-158); null for one. */
    public void setMultisample(dev.ember3d.render.MultisampleTextures textures) {
        postSettings.textures = textures;
    }

    /** Lets the GPU leave out what walls hide, where the platform can (F3-159); null for no. */
    public void setDrawIfSeen(java.util.function.IntConsumer condition) {
        this.condition = condition;
        if (worldPass != null) {
            worldPass.setCondition(condition);
        }
    }

    private java.util.function.IntConsumer condition;
    private boolean joinFixed = true;
    private float detail = 1f;
    private boolean occlusionQueries = true;

    @Override
    public void setJoinFixed(boolean on) {
        joinFixed = on;
        if (worldPass != null) {
            worldPass.setJoinFixed(on);
        }
    }

    @Override
    public int hiddenLastFrame() {
        return worldPass == null ? 0 : worldPass.hiddenModels();
    }

    @Override
    public int joinedLastFrame() {
        return worldPass == null ? 0 : worldPass.joinedModels();
    }

    /** Lets {@code RenderLook.WIRE} work, where the platform can (F3-123). */
    public void setWireframe(java.util.function.Consumer<Boolean> wireframe) {
        this.wireframe = wireframe;
        if (worldPass != null) {
            worldPass.setWireframe(wireframe);
        }
    }

    @Override
    public float renderScale() {
        return post.renderScale();
    }

    @Override
    public void setRenderScale(float scale) {
        post.setRenderScale(scale);
    }

    @Override
    public GraphicsLevel graphicsLevel() {
        return level;
    }

    @Override
    public GraphicsSettings graphics() {
        return settings.get(level);
    }

    @Override
    public void setGraphicsLevel(GraphicsLevel next) {
        level = Objects.requireNonNull(next, "level");
        GraphicsSettings s = settings.computeIfAbsent(next, l -> GraphicsSettings.of(l, tier));
        chooseFeatures();
        String wrong = s.clamp();
        if (wrong != null && materials.devMode()) {
            LOG.warn(wrong);
        }
        post.setRenderScale(s.renderScale);
        postSettings.take(s);
        environment.setLevelShadowDistance(materials.tier() == QualityTier.LOW_POLY ? s.shadowDistance
                : s.cascadeDistance);
        mostLights = s.mostLights;
        litFog = s.litFog;
        occlusion = s.occlusion;
        cascades = s.cascades;
        spotShadows = s.spotShadows;
        pointShadows = s.pointShadows;
        environment.setLevel(next, s.environmentEffects);
        smoothSeeThrough = s.smoothSeeThrough;
        shadowMapSize = s.shadowMapSize;
        instancedShadows = s.instancedShadows;
        unitShadows = s.unitShadows;
        detail = s.detail;
        occlusionQueries = s.occlusionQueries;
        softParticles = s.softParticles && (next == GraphicsLevel.HIGH || materials.depthFetch());
        for (int i = 0; i < billboards.size(); i++) {
            limit(billboards.get(i), s);
        }
        if (worldPass != null) {
            applyLevel(worldPass);
        }
    }

    private boolean softParticles;

    private static void limit(BillboardSource source, GraphicsSettings s) {
        if (source instanceof EffectSink) {
            ((EffectSink) source).limits(s.particles, s.particleShare, s.particleRays);
        }
    }

    private void applyLevel(WorldPass pass) {
        pass.setSoftParticles(softParticles);
        pass.setShadowMapSize(shadowMapSize);
        pass.setLampLimits(mostLights, cascades, spotShadows, pointShadows, litFog, occlusion);
        pass.setInstancedShadows(instancedShadows, unitShadows);
        pass.setLargeScenes(detail, occlusionQueries);
    }

    /**
     * Start of {@code RENDER}: updates the camera, then clears colour and depth of the window, or of the scene target
     * when a post effect is enabled (F3-014) or the last frame drew a model that reads the scene depth and the GPU
     * cannot read the depth buffer in the shader (F3-016).
     */
    public void beginFrame() {
        applyFeatures();
        views.beginFrame();
        lead = views.lead();
        worldDrawn = false;
        if (!lead.onScreen() || lead.isPart()) {   // what no view covers
            clearWindow(clearColor);
        }
        begin(lead);
    }

    /** Binds and clears what a view is drawn into. */
    private void begin(EngineView view) {
        current = view;
        if (!view.isEnabled()) {
            return;   // nothing is on the screen: only the shared work is done for the main view
        }
        boolean onScreen = view.textureId() == null;
        Color clear = view.clearColor(clearColor);
        PostChain chain = view.post();
        if (chain != post) {
            chain.setSettings(postSettings);
            chain.setRenderScale(onScreen ? post.renderScale() : 1f);
        }
        chain.setOutput(view.buffer(), view.x, view.y);
        chain.setFog(worldPass == null ? null : worldPass.screenFog());
        // A part of the window or a texture gets its picture by way of the scene target: shaders count pixels from 0.
        boolean target = !onScreen || view.isPart() || view.pass.drewSceneDepth && !materials.depthFetch();
        if (!chain.begin(view.pass.width, view.pass.height, clear, target)) {
            clearWindow(clear);
        }
    }

    private void clearWindow(Color color) {
        GL20 gl = Gdx.gl;
        gl.glViewport(0, 0, screenWidth, screenHeight);
        gl.glClearColor(color.r, color.g, color.b, color.a);
        gl.glDepthMask(true);
        gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
    }

    /**
     * The world pass (F3-010): draws the models of {@code world}, the current scene's, with the world camera.
     * {@code alpha} blends transforms between fixed steps; {@code devMode} makes misuse throw.
     */
    public void drawWorld(World world, Assets assets, float alpha, float delta, boolean devMode) {
        materials.setDevMode(devMode);
        worldPass();
        environment.advance(delta);
        if (air != null) {
            environment.air(air);
        }
        // the scene target's size: smaller than the window while ember.pixelate is on
        others.clear();
        for (int i = 0; i < views.all.size; i++) {
            EngineView v = views.all.get(i);
            v.pass.background = v.clearColor(clearColor);
            if (v != lead && v.due) {
                others.add(v.pass);
            }
        }
        PassView first = lead.pass;
        first.colors = lead.isEnabled();
        if (first.colors) {
            first.width = lead.post().sceneWidth();
            first.height = lead.post().sceneHeight();
        }
        worldPass.draw(world, assets, first, others, lighting, clearColor, alpha, delta, rebindScene);
        worldDrawn = true;
        environment.endFrame();
    }

    /**
     * Adds a source of camera-facing quads (F3-031), such as the engine's particles, drawn by the world pass after the
     * other transparent materials. The app calls it at boot.
     */
    public void addBillboards(BillboardSource source) {
        java.util.Objects.requireNonNull(source, "source");
        if (billboards.contains(source)) {
            return;
        }
        billboards.add(source);
        limit(source, settings.computeIfAbsent(level, l -> GraphicsSettings.of(l, tier)));
        if (worldPass != null) {
            worldPass.addBillboards(source);
        }
    }

    /** Where the environment's effects and wind go each frame (F3-074); the app sets it at boot. Null is nowhere. */
    public void setAir(AirSink air) {
        this.air = air;
    }

    /** Installs the animation hook (F3-026) for the world pass; the app calls it at boot. Null removes it. */
    public void setModelAnimator(ModelAnimator animator) {
        this.animator = animator;
        if (worldPass != null) {
            worldPass.setModelAnimator(animator);
        }
    }

    /**
     * Sets what materials come from (F3-011): the game's assets, its default shader ({@code EngineConfig
     * .defaultShader}) and dev mode. The engine calls it at boot.
     */
    public void configureMaterials(Assets assets, String defaultShader, boolean devMode) {
        materials.setDevMode(devMode);
        materials.setDefaultShader(defaultShader);
        materials.bind(assets);
        picker.bind(assets);
        worldPass();   // so Materials.warmUp works before the first frame (F3-026)
    }

    private WorldPass worldPass() {
        if (worldPass == null) {
            applyFeatures();
            worldPass = new WorldPass(materials, environment, skyLight);
            worldPass.setSceneDepth(() -> current.post().sceneDepth(), () -> current.post().hasSceneDepth());
            worldPass.setWireframe(wireframe);
            worldPass.setCondition(condition);
            worldPass.setJoinFixed(joinFixed);
            worldPass.setSeeThrough(window);
            worldPass.setGroundShade(groundShade);
            worldPass.setNearLayer(nearLayer, nearFieldOfView);
            worldPass.setDecals(decals);
            for (BillboardSource source : billboards) {
                worldPass.addBillboards(source);
            }
            worldPass.setModelAnimator(animator);
            worldPass.setView(camera, lighting, clearColor);
            worldPass.setViewCulling(viewCulling);
            applyLevel(worldPass);
        }
        return worldPass;
    }

    @Override
    public Picking picking() {
        return picker;
    }

    @Override
    public int shaderVariants() {
        return worldPass == null ? 0 : worldPass.shaderVariants();
    }

    @Override
    public Materials materials() {
        return materials;
    }

    @Override
    public Lighting lighting() {
        return lighting;
    }

    @Override
    public dev.ember3d.render.Exposure exposure() {
        return environment.exposure();
    }

    @Override
    public dev.ember3d.render.LitFog litFog() {
        return environment.litFog();
    }

    @Override
    public dev.ember3d.render.Occlusion occlusion() {
        return environment.occlusion();
    }

    @Override
    public byte[] probePicture(World world, int probe) {
        return worldPass().probeFile(world, probe, materials.assets(), lead.pass, lighting, clearColor);
    }

    @Override
    public dev.ember3d.render.SkyLight skyLight() {
        return skyLight;
    }

    @Override
    public Environments environment() {
        return environment;
    }

    @Override
    public SeeThroughWindow seeThrough() {
        return window;
    }

    @Override
    public GroundShade groundShade() {
        return groundShade;
    }

    @Override
    public dev.ember3d.render.Decals decals() {
        return decals;
    }

    @Override
    public PostEffects postEffects() {
        return post;
    }

    /**
     * End of the world pass: runs the post effect chain into the window (F3-014), draws the other views (F3-123), then
     * restores the whole-window viewport for the UI and overlays. {@code delta} feeds the effects' {@code u_time}.
     *
     * @param shapes draws the debug shapes with a camera's matrix into the picture that is bound; or null
     */
    public void endFrame(float delta, java.util.function.Consumer<Matrix4> shapes) {
        if (lead.isEnabled()) {
            finish(lead, delta, shapes);
        }
        if (worldDrawn) {
            for (int i = 0; i < views.all.size; i++) {
                EngineView v = views.all.get(i);
                if (v == lead || !v.due) {
                    continue;
                }
                begin(v);
                v.pass.width = v.post().sceneWidth();
                v.pass.height = v.post().sceneHeight();
                worldPass.drawView(v.pass);
                finish(v, delta * v.every, shapes);
                v.drawn = true;
            }
            worldPass.endViews();
        }
        current = lead;
        Gdx.gl.glViewport(0, 0, screenWidth, screenHeight);
    }

    /** As {@link #endFrame(float, java.util.function.Consumer)}, without debug shapes. */
    public void endFrame(float delta) {
        endFrame(delta, null);
    }

    private void finish(EngineView v, float delta, java.util.function.Consumer<Matrix4> shapes) {
        v.place();   // the size on the screen again, not the scene target's
        PerspectiveCamera c = v.camera();
        v.post().follow(c, delta);
        v.post().finish(delta, c.near, c.far, v.pass.width, v.pass.height);
        if (shapes == null || !v.debugShapes) {
            return;
        }
        if (v.textureId() == null) {
            Gdx.gl.glViewport(v.x, v.y, v.pass.width, v.pass.height);
            shapes.accept(c.combined);
        } else {
            v.buffer().bind();
            Gdx.gl.glViewport(0, 0, v.pass.width, v.pass.height);
            shapes.accept(turned.setToScaling(1f, -1f, 1f).mul(c.combined));   // as the picture is
            FrameBuffer.unbind();
        }
    }

    /** The screen-space batch for the UI and overlays; each user begins and ends it with its own projection. */
    public Batch batch() {
        return batch;
    }

    /** Safe-area insets in back-buffer pixels (window edges: left, top, right, bottom). */
    public void setSafeInsets(int left, int top, int right, int bottom) {
        insetLeft = Math.max(0, left);
        insetTop = Math.max(0, top);
        insetRight = Math.max(0, right);
        insetBottom = Math.max(0, bottom);
    }

    @Override
    public PerspectiveCamera camera() {
        return camera;
    }

    @Override
    public void setFlatView(float height) {
        views.main().setFlatView(height);
        camera.update();
    }

    @Override
    public void setNearLayer(int layer, float fieldOfView) {
        if (layer < -1 || layer == 0 || layer > 31) {
            throw new IllegalArgumentException("The near layer is " + layer + " and must be 1 to 31, or -1 for none; "
                    + "0 is everything else's");
        }
        if (layer > 0 && !(fieldOfView >= 1f && fieldOfView <= 170f)) {
            throw new IllegalArgumentException("fieldOfView is " + fieldOfView + " and must be 1 to 170 degrees");
        }
        nearLayer = layer;
        nearFieldOfView = layer > 0 ? fieldOfView : nearFieldOfView;
        if (worldPass != null) {
            worldPass.setNearLayer(nearLayer, nearFieldOfView);
        }
    }

    @Override
    public int nearLayer() {
        return nearLayer;
    }

    @Override
    public float nearFieldOfView() {
        return nearFieldOfView;
    }

    @Override
    public Color getClearColor(Color out) {
        return out.set(clearColor);
    }

    @Override
    public void setClearColor(float r, float g, float b, float a) {
        clearColor.set(r, g, b, a);
    }

    @Override
    public int screenWidth() {
        return screenWidth;
    }

    @Override
    public int screenHeight() {
        return screenHeight;
    }

    @Override
    public Rectangle getSafeArea(Rectangle out) {
        return out.set(insetLeft, insetBottom, Math.max(0, screenWidth - insetLeft - insetRight),
                Math.max(0, screenHeight - insetTop - insetBottom));
    }

    @Override
    public QualityTier qualityTier() {
        return tier;
    }

    @Override
    public int renderCallsLastFrame() {
        return worldPass == null ? 0 : worldPass.drawCalls();
    }

    @Override
    public int culledLastFrame() {
        return worldPass == null ? 0 : worldPass.culledModels();
    }

    @Override
    public int mostLampsLastFrame() {
        return worldPass == null ? 0 : worldPass.fullestBlock();
    }

    /** View culling on or off (F3-036); set from {@code EngineConfig.viewCulling} when the engine starts. */
    public void setViewCulling(boolean enabled) {
        viewCulling = enabled;
        if (worldPass != null) {
            worldPass.setViewCulling(enabled);
        }
    }

    @Override
    public void dispose() {
        if (worldPass != null) {
            worldPass.dispose();
            worldPass = null;
        }
        views.dispose();
        groundShade.dispose();
        materials.dispose();
        batch.dispose();
    }
}
