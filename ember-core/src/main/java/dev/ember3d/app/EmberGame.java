package dev.ember3d.app;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.animation.internal.AnimationPlayer;
import dev.ember3d.animation.internal.Characters;
import dev.ember3d.assets.internal.AssetManifest;
import dev.ember3d.assets.internal.GdxAssets;
import dev.ember3d.audio.internal.GdxAudio;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.GdxClock;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.debug.internal.GdxDebugCanvas;
import dev.ember3d.event.AppResumed;
import dev.ember3d.event.AppSuspended;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.internal.GdxRenderer;
import dev.ember3d.save.SaveStore;
import dev.ember3d.save.internal.FileSaveStore;
import dev.ember3d.save.internal.SaveFolders;
import dev.ember3d.ui.Insets;
import dev.ember3d.ui.Ui;
import dev.ember3d.ui.UiMode;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * The single entry point of an Ember3D game (F3-004, ported from Ember2D F-001): a libGDX
 * {@link ApplicationListener} that boots the engine, owns the application lifecycle, builds the
 * {@link EngineContext} and shuts down cleanly.
 *
 * <p>Games configure it rather than override its loop: pass an {@link EngineConfig} and, to add game
 * services, override {@link #configureContext(EngineContext.Builder)}. The lifecycle methods are final.
 *
 * <p>State changes follow {@code CREATED -> RUNNING <-> SUSPENDED -> DISPOSED}. A repeated suspend or resume
 * is ignored (some backends report them twice); any other unexpected call throws
 * {@link IllegalStateException}. {@code dispose()} after shutdown does nothing.
 */
@PublicApi
public class EmberGame implements ApplicationListener {

    private static final Log LOG = Log.get("core");
    /** The asset group loaded at boot (F-008). */
    static final String GLOBAL_GROUP = "global";

    private final EngineConfig config;
    private final Function<EngineConfig, GdxAssets> assetsFactory;
    private final Function<EngineConfig, GdxRenderer> rendererFactory;
    private GdxAssets assets;
    private GdxRenderer renderer;
    private GdxDebugCanvas debugCanvas;
    private TouchControlsOverlay controlsOverlay;
    private TransitionOverlay transitionOverlay;
    private AppState state = AppState.CREATED;
    private EngineContext context;
    private GameLoop loop;
    private HotReload hotReload;
    private GdxAudio audio;
    private int hotReloadResets;

    public EmberGame(EngineConfig config) {
        this(config, c -> c.devMode && c.assetsDir != null ? GdxAssets.load(c.assetManifest, c.assetsDir,
                c.assetOverlay)
                : GdxAssets.load(c.assetManifest));
    }

    /** For tests: supplies the asset service instead of reading the manifest from the game's assets. */
    EmberGame(EngineConfig config, Function<EngineConfig, GdxAssets> assetsFactory) {
        this(config, assetsFactory, c -> {
            GdxRenderer renderer = GdxRenderer.create(c.qualityTier, c.backgroundColor);
            if (renderer != null) {
                renderer.setViewCulling(c.viewCulling);
                renderer.setFeatures(c.features);
                renderer.setGraphicsLevel(graphicsLevel(c, Gdx.app == null ? null : Gdx.app.getType()));
            }
            return renderer;
        });
    }

    /** The level to start at (F3-083): the config's, or the device's default. */
    static GraphicsLevel graphicsLevel(EngineConfig config, Application.ApplicationType device) {
        if (config.graphicsLevel != null) {
            return config.graphicsLevel;
        }
        return device == Application.ApplicationType.Android || device == Application.ApplicationType.iOS
                ? GraphicsLevel.MEDIUM : GraphicsLevel.HIGH;
    }

    /** For tests: also supplies the renderer (null for none, as on headless backends). */
    EmberGame(EngineConfig config, Function<EngineConfig, GdxAssets> assetsFactory,
            Function<EngineConfig, GdxRenderer> rendererFactory) {
        this.config = Objects.requireNonNull(config, "config");
        this.assetsFactory = Objects.requireNonNull(assetsFactory, "assetsFactory");
        this.rendererFactory = Objects.requireNonNull(rendererFactory, "rendererFactory");
    }

    /** Adds game services to the context. Called once during {@code create()}. */
    protected void configureContext(EngineContext.Builder builder) {
    }

    /**
     * The engine context.
     *
     * @throws IllegalStateException before {@code create()} has completed
     */
    public final EngineContext context() {
        if (context == null) {
            throw new IllegalStateException("The EngineContext is available after create(); state is " + state);
        }
        return context;
    }

    public final AppState state() {
        return state;
    }

    @Override
    public final void create() {
        requireState("create", AppState.CREATED);
        long start = System.nanoTime();
        config.validate();
        LOG.info("Starting Ember3D: " + config);
        EngineContext.Builder builder = new EngineContext.Builder(config);
        assets = assetsFactory.apply(config);
        try {
            assets.setTiledProject(config.tiledProject);
            builder.assets(assets);
            renderer = rendererFactory.apply(config);
            if (renderer != null) {
                renderer.configureMaterials(assets, config.defaultShader, config.devMode);   // F3-011
                builder.renderer(renderer);
            }
            builder.saves(createSaveStore());   // a game may replace it in configureContext
            configureContext(builder);
            context = builder.build();
            if (renderer != null) {
                renderer.setModelAnimator(new AnimationPlayer(context.events(), assets));   // F3-026
                renderer.addBillboards(context.particlePool());   // F3-031
                renderer.addBillboards(context.particlePool().surrounding());   // F3-074
                renderer.setAir(context.particlePool().surrounding());
                context.particlePool().playing().host(new GameEffects(context));   // F3-120
                renderer.addBillboards(context.particlePool().playing());
                renderer.addBillboards(context.particlePool().ribbons());   // F3-121
            }
            if (assets.manifest().group(GLOBAL_GROUP) != null) {
                assets.loadGroup(GLOBAL_GROUP).finish();
            }
            loadInputBindings(builder.inputState());
            EngineSettings.apply(context);   // stored volumes, controls and keys, before the first scene (I-230)
        } catch (RuntimeException e) {
            if (renderer != null) {
                renderer.dispose();
                renderer = null;
            }
            assets.dispose();
            assets = null;
            context = null;
            throw e;
        }
        if (renderer != null) {
            DefaultInput uiInput = builder.inputState();
            context.scenes().setUiFactory(() -> {
                Ui ui = new Ui(renderer.batch(), uiInput);
                layoutCurrent(ui);   // sized before the scene builds its widgets (dp sizes need it)
                return ui;
            });
        }
        if (context.audio() instanceof GdxAudio engineAudio) {
            audio = engineAudio;
            for (AssetManifest.Entry entry : assets.manifest().entries()) {
                if (entry.maxInstances() > 0) {
                    audio.setLimit(entry.id(), entry.maxInstances());
                }
            }
            assets.setBeforeRelease(audio::release);
        }
        DefaultInput input = builder.inputState();
        if (renderer != null) {
            input.setPointerRays(renderer.views().main()::ray);   // F3-002: the pointer gets a camera
            renderer.setMultisample(config.multisample);
            renderer.setDrawIfSeen(config.drawIfSeen);
            renderer.setWireframe(config.devMode ? config.wireframe : null);
        }
        if (Gdx.graphics != null) {
            input.setDensity(Gdx.graphics.getDensity());   // touch thresholds are in dp
        }
        boolean touchDevice = Gdx.app != null && (Gdx.app.getType() == Application.ApplicationType.Android
                || Gdx.app.getType() == Application.ApplicationType.iOS);
        if (Gdx.app != null && Gdx.app.getType() == Application.ApplicationType.Android) {
            context.particles().setDensity(0.4f);   // before the first scene, which may have its own setting
        }
        input.setAutoHide(config.touchControls == TouchControlsMode.AUTO);
        input.setTouchControlsVisible(config.touchControls == TouchControlsMode.ALWAYS
                || (config.touchControls == TouchControlsMode.AUTO && touchDevice));
        if (Gdx.graphics != null) {
            input.setScreenSize(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        }
        if (Gdx.app != null) {
            // On Android every finger is reported as mouse button 0: fingers must not drive MOUSE_* bindings.
            input.source().setMouseButtons(Gdx.app.getType() != Application.ApplicationType.Android
                    && Gdx.app.getType() != Application.ApplicationType.iOS);
        }
        if (Gdx.input != null) {
            // The top scene's UI gets pointer and key events first; what it does not handle goes to the game (F-012).
            Gdx.input.setInputProcessor(new InputMultiplexer(new UiInputRouter(context.scenes()), input.source()));
            Gdx.input.setCatchKey(Input.Keys.BACK, input.bindings().binds("BACK"));
        }
        if (config.devMode && config.assetWatcher != null) {
            hotReload = new HotReload(config.assetWatcher, assets, context.scenes(), builder.eventBus(), input,
                    config.inputBindings);
            LOG.info("Hot reload on: watching " + config.assetsDir);
        }
        EnginePhaseRunner phases = new EnginePhaseRunner(context.timers(), context.tweens(), builder.eventBus(), input,
                this::updateAssets, this::beginRender, this::endRender, context.scenes()::runPhase);
        loop = new GameLoop(new GdxClock(), builder.timeState(), phases, config.maxCatchUpSteps);
        if (config.firstScene != null) {
            context.scenes().push(Objects.requireNonNull(config.firstScene.get(), "EngineConfig.firstScene returned null"));
            context.scenes().applyPending();   // enter now, so a broken first scene fails at boot
        }
        input.pollGamepadNow();    // starts the controller backend now, not in the first game frame (I-530)
        loop.resetAccumulator();   // the first frame is long (boot); do not catch up on it
        state = AppState.RUNNING;
        if (config.devMode) {
            LOG.info("Boot took " + (System.nanoTime() - start) / 1_000_000 + " ms");
        }
    }

    @Override
    public final void resize(int width, int height) {
        requireStarted("resize");
        if (renderer != null) {
            // The viewport works in real pixels (the back buffer), which can differ from the logical size.
            renderer.resize(Gdx.graphics != null ? Gdx.graphics.getBackBufferWidth() : width,
                    Gdx.graphics != null ? Gdx.graphics.getBackBufferHeight() : height);
        }
        ((DefaultInput) context.input()).setScreenSize(width, height);   // touch coordinates use the logical size
        updateSafeInsets();
        context.forEachLifecycleListener("onResize", listener -> listener.onResize(width, height));
    }

    @Override
    public final void render() {
        requireStarted("render");
        if (state != AppState.RUNNING) {
            return;
        }
        DebugOverlay debug = context.debug();
        if (debug.isAvailable() && Gdx.input != null && Gdx.input.isKeyJustPressed(Input.Keys.F3)) {
            debug.toggle();   // a raw key on purpose: works without bindings (F-005 keeps it out of the actions)
        }
        long start = System.nanoTime();
        try {
            loop.frame();
        } catch (RuntimeException e) {
            // Dev and release both rethrow: in release the platform crash handler writes the crash log
            // (desktop CrashLog). A fatal error screen (F-001) is not implemented yet.
            LOG.error("Uncaught exception in frame", e);
            throw e;
        }
        long worked = System.nanoTime() - start;
        context.frameWorked(worked);
        if (context.saves() instanceof FileSaveStore store) {
            store.update();
        }
        if (debug.isVisible()) {
            if (renderer != null) {
                debug.recordScene(renderer.hiddenLastFrame(), renderer.joinedLastFrame());
            }
            Scene scene = context.scenes().current();
            debug.recordFrame(context.time().unscaledDelta(), worked, context.time().fixedTick(),
                    context.time().droppedFixedSteps(), scene == null ? 0 : scene.worldInternal().entityCount(),
                    renderer == null ? 0 : renderer.renderCallsLastFrame(),
                    renderer == null ? 0 : renderer.culledLastFrame());
        }
    }

    @Override
    public final void pause() {
        requireStarted("pause");
        if (state == AppState.SUSPENDED) {
            LOG.debug("pause() while already suspended; ignored");
            return;
        }
        state = AppState.SUSPENDED;
        LOG.info("Suspended");
        context.input().releaseAll();   // no stuck keys: key-up events can be lost while suspended
        if (audio != null) {
            audio.suspend();
        }
        context.forEachLifecycleListener("onSuspend", AppLifecycleListener::onSuspend);
        context.events().publish(new AppSuspended());
        try {
            EngineSettings.capture(context);   // Android may kill a suspended app: write settings and saves now
            if (context.saves() instanceof FileSaveStore store) {
                store.onSuspend();
            } else {
                context.saves().flush();
            }
        } catch (RuntimeException e) {
            LOG.error("Saving on suspend failed", e);
        }
    }

    @Override
    public final void resume() {
        requireStarted("resume");
        if (state == AppState.RUNNING) {
            LOG.debug("resume() while already running; ignored");
            return;
        }
        state = AppState.RUNNING;
        loop.resetAccumulator();
        LOG.info("Resumed");
        if (audio != null) {
            audio.resume();
        }
        context.forEachLifecycleListener("onResume", AppLifecycleListener::onResume);
        context.events().publish(new AppResumed());
    }

    @Override
    public final void dispose() {
        if (state == AppState.DISPOSED) {
            return;
        }
        AppState previous = state;
        state = AppState.DISPOSED;
        if (previous == AppState.CREATED) {
            return; // never started: nothing to release
        }
        context.scenes().exitAll();
        try {
            context.saveSettings();
        } catch (RuntimeException e) {
            LOG.error("Saving settings at shutdown failed", e);
        }
        if (audio != null) {
            audio.stopAll();
        }
        if (config.devMode && config.assetWatcher != null) {
            config.assetWatcher.close();
        }
        if (Gdx.input != null) {
            Gdx.input.setInputProcessor(null);
        }
        List<RuntimeException> failures = context.disposeServices();
        if (debugCanvas != null) {
            debugCanvas.dispose();
        }
        if (controlsOverlay != null) {
            controlsOverlay.dispose();
        }
        if (transitionOverlay != null) {
            transitionOverlay.dispose();
        }
        if (renderer != null) {
            renderer.dispose();   // engine-owned; after the game's services (reverse boot order)
        }
        Characters.forget(assets);
        assets.dispose();
        LOG.info(failures.isEmpty() ? "Shut down" : "Shut down with " + failures.size() + " disposal failure(s)");
    }

    /** Saves on disk when {@link EngineConfig#saveFolder} is set and a libGDX backend runs, otherwise in memory. */
    private SaveStore createSaveStore() {
        FileSaveStore store = new FileSaveStore(SaveFolders.forGame(config.saveFolder), config.saveSlots, config.saveVersion, System::currentTimeMillis);
        LOG.info("Saves in " + store.location());
        return store;
    }

    /** Loads and validates {@link EngineConfig#inputBindings} (already loaded with the global group if listed there). */
    private void loadInputBindings(DefaultInput input) {
        String id = config.inputBindings;
        if (id == null) {
            return;
        }
        AssetManifest.Entry entry = assets.manifest().find(id);
        if (entry == null) {
            throw new EngineConfigException(List.of("inputBindings: asset ID \"" + id
                    + "\" is not in the asset manifest " + assets.manifest().source()));
        }
        if (entry.type() != AssetManifest.Type.JSON) {
            throw new EngineConfigException(List.of("inputBindings: asset \"" + id + "\" must be of type json (is "
                    + entry.type() + ")"));
        }
        input.setBindings(InputBindings.parse(assets.get(id, JsonValue.class), entry.path()));
        LOG.debug("Input bindings " + entry.path() + ": " + input.bindings().actions().size() + " action(s), "
                + input.bindings().axes().size() + " axis/axes, contexts " + input.bindings().contexts());
    }

    private void updateAssets() {
        assets.update();
        if (audio != null) {
            if (renderer != null) {
                audio.setCamera(renderer.camera());   // F3-032: the listener, from last frame's camera
            }
            audio.update(context.time().unscaledDelta());   // fades run on real time
        }
        if (hotReload == null) {
            return;
        }
        if (hotReload.step()) {
            hotReloadResets = 2;   // this frame and the next (a scene restart) are long: do not catch up on them
        }
        if (hotReloadResets > 0) {
            hotReloadResets--;
            loop.resetAccumulator();
        }
    }

    private final java.util.function.Consumer<com.badlogic.gdx.math.Matrix4> debugShapes =
            combined -> context.debug().drawShapes(debugCanvas, combined);

    private void beginRender() {
        if (renderer != null) {
            renderer.beginFrame();
        }
    }

    private void endRender() {
        if (renderer == null) {
            return;
        }
        DebugOverlay debug = context.debug();
        if (debug.isVisible() && debugCanvas == null) {
            debugCanvas = new GdxDebugCanvas(renderer.batch());   // created on first use: zero cost until shown
        }
        Scene scene = context.scenes().current();
        if (scene != null) {
            renderer.drawWorld(scene.worldInternal(), context.assets(), context.time().alpha(), context.time().delta(),
                    config.devMode);   // F3-010: after the game's RENDER systems
        }
        // Post effects (F3-014) and other views (F3-123), each with the debug shapes over it (F3-020); then the UI.
        renderer.endFrame(context.time().delta(), debug.isVisible() ? debugShapes : null);
        debug.clearShapes();
        drawUi();
        drawTransition();
        if (debug.isVisible()) {
            debug.renderPanel(debugCanvas, renderer.screenWidth(), renderer.screenHeight());
        }
        DefaultInput input = (DefaultInput) context.input();
        if (input.touchControlsActive() && Gdx.graphics != null) {
            if (controlsOverlay == null) {
                Skin custom = config.touchControlsSkin == null ? null
                        : context.assets().get(config.touchControlsSkin, Skin.class);
                controlsOverlay = new TouchControlsOverlay(custom);   // created on first use
            }
            controlsOverlay.draw(input.touchControls(), renderer.batch(), Gdx.graphics.getWidth(),
                    Gdx.graphics.getHeight());
        }
    }

    /** The scene transition cover and the loading screen, while a transition runs (F-010, I-240). */
    private void drawTransition() {
        SceneManager scenes = context.scenes();
        float alpha = scenes.coverAlpha();
        if (alpha <= 0f) {
            return;
        }
        if (transitionOverlay == null) {
            transitionOverlay = new TransitionOverlay();   // created on first use
        }
        transitionOverlay.draw(renderer.batch(), renderer.screenWidth(), renderer.screenHeight(), scenes.coverColor(),
                alpha, config.loadingScreen, scenes.loadingProgress());
    }

    /** The top scene's UI, if it has one: laid out, advanced on real time and drawn above the world (F-012). */
    private void drawUi() {
        Ui ui = context.scenes().currentUi();
        if (ui == null) {
            return;
        }
        layoutCurrent(ui);
        ui.act(context.time().unscaledDelta());
        renderer.batch().setColor(Color.WHITE);
        ui.draw();
    }

    private void layoutCurrent(Ui ui) {
        Rectangle safe = renderer.getSafeArea(new Rectangle());
        Insets insets = new Insets(safe.x, renderer.screenHeight() - safe.y - safe.height,
                renderer.screenWidth() - safe.x - safe.width, safe.y);
        layoutUi(ui, config, renderer.screenWidth(), renderer.screenHeight(), insets,
                Gdx.graphics != null ? Gdx.graphics.getDensity() : 1f);
    }

    /** Reads the safe-area insets (or the dev simulation) and passes them to the renderer and the controls. */
    private void updateSafeInsets() {
        Insets px = Insets.NONE;
        if (config.devMode && config.simulatedSafeInsets != null) {
            px = config.simulatedSafeInsets;
        } else if (Gdx.graphics != null) {
            px = new Insets(Gdx.graphics.getSafeInsetLeft(), Gdx.graphics.getSafeInsetTop(),
                    Gdx.graphics.getSafeInsetRight(), Gdx.graphics.getSafeInsetBottom());
        }
        if (renderer != null) {
            renderer.setSafeInsets((int) px.left(), (int) px.top(), (int) px.right(), (int) px.bottom());
        }
        ((DefaultInput) context.input()).setSafeInsets(px.left(), px.top(), px.right(), px.bottom());
    }

    /**
     * Lays out a scene's UI on the whole window (F3-004). {@link UiMode#SCREEN}: screen pixels divided by
     * {@code uiScale} (0: the density, at least 1). {@link UiMode#VIRTUAL}: {@code uiWidth x uiHeight} scaled uniformly
     * to fit the window, the spare width or height added to the UI area, so there are no bars. The safe-area insets
     * (window pixels) become UI units.
     */
    static void layoutUi(Ui ui, EngineConfig config, int screenWidth, int screenHeight, Insets insetsPx,
            float density) {
        float pixelsPerDp = density > 0f ? density : 1f;
        float scale = config.uiMode == UiMode.VIRTUAL
                ? Math.min(screenWidth / (float) config.uiWidth, screenHeight / (float) config.uiHeight)
                : config.uiScale > 0f ? config.uiScale : Math.max(1f, pixelsPerDp);
        ui.layout(screenWidth / scale, screenHeight / scale, 0, 0, screenWidth, screenHeight);
        ui.setScreenMetrics(new Insets(insetsPx.left() / scale, insetsPx.top() / scale, insetsPx.right() / scale,
                insetsPx.bottom() / scale), pixelsPerDp, scale);
    }

    private void requireState(String call, AppState expected) {
        if (state != expected) {
            throw new IllegalStateException(call + "() is only allowed in state " + expected + "; state is " + state);
        }
    }

    private void requireStarted(String call) {
        if (state == AppState.CREATED || state == AppState.DISPOSED) {
            throw new IllegalStateException(call + "() is only allowed after create() and before dispose(); state is "
                    + state);
        }
    }
}
