package dev.ember3d.app;

import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.math.collision.Ray;
import dev.ember3d.assets.Assets;
import dev.ember3d.audio.Audio;
import dev.ember3d.audio.internal.GdxAudio;
import dev.ember3d.save.SaveResult;
import dev.ember3d.i18n.Strings;
import dev.ember3d.save.SaveStore;
import dev.ember3d.save.WorldFlags;
import dev.ember3d.save.internal.FileSaveStore;
import dev.ember3d.save.internal.MemorySaveFiles;
import dev.ember3d.core.Log;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.particles.Particles;
import dev.ember3d.particles.internal.ParticlePool;
import dev.ember3d.render.RenderView;
import dev.ember3d.render.Renderer;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.core.Time;
import dev.ember3d.core.Timers;
import dev.ember3d.core.Tweens;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.event.EventBus;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.scene3d.SpawnPoint;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.input.Input;
import dev.ember3d.input.InputBindings;
import dev.ember3d.input.PlayerInputs;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.input.internal.DefaultPlayerInputs;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * The service container passed to scenes and systems (F-019). Built once at boot by {@link EmberGame}; there
 * is no global static access (logging excepted).
 *
 * <p>Engine services get typed accessors as they arrive in Phase 1 ({@code time()}, {@code events()},
 * {@code assets()}, ...). Games add their own services in {@link EmberGame#configureContext(Builder)}. A
 * registered service that implements {@link AppLifecycleListener} receives lifecycle callbacks; one that
 * implements libGDX {@link Disposable} is disposed at shutdown, in reverse registration order.
 */
@PublicApi
public final class EngineContext {

    private static final Log LOG = Log.get("core");

    private final EngineConfig config;
    private final TimeState time;
    private final Timers timers;
    private final Tweens tweens;
    private final DefaultEventBus events;
    private final DefaultInput input;
    private final PlayerInputs playerInputs;
    private final Assets assets;
    private final PrefabLibrary prefabs;
    private final Renderer renderer;
    private final SceneManager scenes;
    private final DebugOverlay debug;
    private final Audio audio;
    private final SaveStore saves;
    private final WorldFlags flags;
    private final Strings strings;
    private final ParticlePool particles = new ParticlePool();
    private final Map<Class<?>, Object> services;
    private final List<Object> instancesInOrder;
    private float lastFrameWorkMillis;
    private RenderView pointerView;

    private EngineContext(EngineConfig config, TimeState time, Timers timers, Tweens tweens, DefaultEventBus events,
            DefaultInput input, PlayerInputs playerInputs, Assets assets, PrefabLibrary prefabs, Renderer renderer,
            SceneManager scenes, DebugOverlay debug, Audio audio, SaveStore saves, WorldFlags flags, Strings strings,
            Map<Class<?>, Object> services) {
        this.config = config;
        this.time = time;
        this.timers = timers;
        this.tweens = tweens;
        this.events = events;
        this.input = input;
        this.playerInputs = playerInputs;
        this.assets = assets;
        this.prefabs = prefabs;
        this.renderer = renderer;
        this.scenes = scenes;
        this.debug = debug;
        this.audio = audio;
        this.saves = saves;
        this.flags = flags;
        this.strings = strings;
        particles.bind(assets, config.devMode);   // effect files (F3-074)
        this.services = Collections.unmodifiableMap(new LinkedHashMap<>(services));
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<Object> ordered = new ArrayList<>();
        for (Object service : services.values()) {
            if (seen.add(service)) {
                ordered.add(service);
            }
        }
        this.instancesInOrder = List.copyOf(ordered);
    }

    /** The configuration the engine was started with. */
    public EngineConfig config() {
        return config;
    }

    /** Frame timing, game time, pause and time scale. */
    public Time time() {
        return time;
    }

    /** Delayed and repeating actions in game time (F-002). */
    public Timers timers() {
        return timers;
    }

    /** Float property animation in game time (F-002). */
    public Tweens tweens() {
        return tweens;
    }

    /** The event bus: immediate and queued events (F-019). */
    public EventBus events() {
        return events;
    }

    /** Named input actions and axes (F-005). */
    public Input input() {
        return input;
    }

    /** A seat with an input of its own for each of up to four people at this device (F3-180). */
    public PlayerInputs playerInputs() {
        return playerInputs;
    }

    /**
     * Assets by logical ID (F-008).
     *
     * @throws IllegalStateException in a context built without an asset service (tests)
     */
    public Assets assets() {
        if (assets == null) {
            throw new IllegalStateException("This EngineContext has no asset service; set one with Builder.assets(...)");
        }
        return assets;
    }

    /**
     * JSON prefabs and the component registry (F3-003).
     *
     * @throws IllegalStateException in a context built without an asset service (tests)
     */
    public PrefabLibrary prefabs() {
        if (prefabs == null) {
            throw new IllegalStateException("This EngineContext has no asset service, so no prefabs; set one with "
                    + "Builder.assets(...)");
        }
        return prefabs;
    }

    /**
     * The world renderer and its camera (F3-004; Phase 1 adds models, lights and effects).
     *
     * @throws IllegalStateException without OpenGL (headless backends) or in a context built without one (tests)
     */
    public Renderer renderer() {
        if (renderer == null) {
            throw new IllegalStateException("This EngineContext has no renderer (headless backend or test context); "
                    + "set one with Builder.renderer(...)");
        }
        return renderer;
    }

    /** Whose rays the pointer has (F3-181); null for the main view. */
    void setPointerView(RenderView view) {
        pointerView = view;
    }

    Ray pointerRay(float x, float y, Ray out) {
        return (pointerView != null ? pointerView : renderer.views().main()).ray(x, y, out);
    }

    /** The renderer, or null without one (engine use: headless contexts and tests). */
    Renderer rendererOrNull() {
        return renderer;
    }

    /**
     * The particle pool (F3-031): effects defined by name, bursts and emissions. Particles move while the world is
     * drawn (none move in a context without a renderer) and are cleared when the scene's world changes.
     */
    public Particles particles() {
        return particles;
    }

    /** The pool behind {@link #particles()}, which the engine hands to the renderer. */
    ParticlePool particlePool() {
        return particles;
    }

    /**
     * Sound effects, music and volumes (F-011).
     *
     * @throws IllegalStateException in a context built without an asset service or audio (tests)
     */
    public Audio audio() {
        if (audio == null) {
            throw new IllegalStateException("This EngineContext has no audio; set one with Builder.audio(...) or "
                    + "Builder.assets(...)");
        }
        return audio;
    }

    /**
     * Localised text (F-025).
     *
     * @throws IllegalStateException for a context without assets
     */
    public Strings strings() {
        if (strings == null) {
            throw new IllegalStateException("This EngineContext has no assets, so no localised text; set them with "
                    + "Builder.assets(...)");
        }
        return strings;
    }

    /** The world flags of this play-through (F-013, I-430); save them into a slot with {@code flags().save(data)}. */
    public WorldFlags flags() {
        return flags;
    }

    /** Save slots, global data and settings (F-013). */
    public SaveStore saves() {
        return saves;
    }

    /**
     * Copies the engine's settings (volumes, vibration, on-screen controls layout, rebound keys) into
     * {@code saves().settings()} and writes what changed (F-013, I-230). The engine also does this on suspend and at
     * shutdown.
     */
    public SaveResult saveSettings() {
        EngineSettings.capture(this);
        return saves.flush();
    }

    /** The scene stack (F-010). */
    public SceneManager scenes() {
        return scenes;
    }

    /** The debug overlay (F-014); always present, does nothing while hidden. */
    public DebugOverlay debug() {
        return debug;
    }

    /**
     * How long the frame before this one took from its first phase to the end of its drawing, in milliseconds (F3-094):
     * the time between two frames without the wait for the display, though a driver may wait inside a drawing call.
     */
    public float lastFrameWorkMillis() {
        return lastFrameWorkMillis;
    }

    void frameWorked(long nanos) {
        lastFrameWorkMillis = nanos / 1e6f;
    }

    /**
     * Returns the service registered for a type.
     *
     * @throws IllegalArgumentException if nothing is registered for the type; the message lists what is
     */
    public <T> T service(Class<T> type) {
        return findService(type).orElseThrow(() -> new IllegalArgumentException(
                "No service registered for " + type.getName() + ". Registered: " + registeredNames()));
    }

    /** Returns the service registered for a type, if any. */
    public <T> Optional<T> findService(Class<T> type) {
        return Optional.ofNullable(type.cast(services.get(type)));
    }

    void forEachLifecycleListener(String callback, Consumer<AppLifecycleListener> action) {
        for (Object service : instancesInOrder) {
            if (service instanceof AppLifecycleListener listener) {
                try {
                    action.accept(listener);
                } catch (RuntimeException e) {
                    LOG.error(callback + " failed in " + service.getClass().getName(), e);
                }
            }
        }
    }

    /** Disposes services in reverse registration order; returns the failures (already logged). */
    List<RuntimeException> disposeServices() {
        List<RuntimeException> failures = new ArrayList<>();
        for (int i = instancesInOrder.size() - 1; i >= 0; i--) {
            if (instancesInOrder.get(i) instanceof Disposable disposable) {
                try {
                    disposable.dispose();
                    LOG.debug("Disposed " + disposable.getClass().getName());
                } catch (RuntimeException e) {
                    LOG.error("Disposing " + disposable.getClass().getName() + " failed; continuing shutdown", e);
                    failures.add(e);
                }
            }
        }
        return failures;
    }

    private String registeredNames() {
        return services.isEmpty() ? "none"
                : services.keySet().stream().map(Class::getName).collect(Collectors.joining(", "));
    }

    /** Builds an {@link EngineContext}; used by {@link EmberGame} and by tests that need a context with fakes. */
    public static final class Builder {

        private final EngineConfig config;
        private final TimeState time;
        private final Timers timers;
        private final Tweens tweens;
        private final DefaultEventBus events;
        private final DefaultInput input;
        private final DefaultPlayerInputs playerInputs;
        private final ComponentRegistry components = new ComponentRegistry();
        private Assets assets;
        private Renderer renderer;
        private Audio audio;
        private SaveStore saves;
        private final WorldFlags flags;
        private final SceneManager scenes;
        private final DebugOverlay debug;
        private final Map<Class<?>, Object> services = new LinkedHashMap<>();

        public Builder(EngineConfig config) {
            this.config = Objects.requireNonNull(config, "config");
            this.time = new TimeState(config.fixedStep);
            this.timers = new Timers(time);
            this.tweens = new Tweens(time);
            this.events = new DefaultEventBus(config.devMode);
            this.flags = new WorldFlags(events);
            this.input = new DefaultInput(time, events);
            this.playerInputs = new DefaultPlayerInputs(time, events, input);
            // F3-021: ember.scene3d's components (data cannot name them: scene3d uses data, no package cycles)
            components.register(LevelNode.class, LevelNode::new);
            components.register(SpawnPoint.class, SpawnPoint::new);
            if (config.components != null) {
                config.components.register(components);
            }
            this.scenes = new SceneManager(time, events, config.devMode);
            this.debug = new DebugOverlay(config.devMode || config.debugOverlayInRelease, config.debugOverlayVisibleAtStart);
        }

        /** The time the context will expose; the engine drives it from the game loop. */
        TimeState timeState() {
            return time;
        }

        /** Sets the asset service; the engine sets its own, tests may set a fake. */
        public Builder assets(Assets assets) {
            this.assets = Objects.requireNonNull(assets, "assets");
            return this;
        }

        /** Sets the audio service; by default the engine builds one over the asset service (tests may set a fake). */
        public Builder audio(Audio audio) {
            this.audio = Objects.requireNonNull(audio, "audio");
            return this;
        }

        /** Sets the save store; by default an in-memory one (the engine sets one over files when saving is on). */
        public Builder saves(SaveStore saves) {
            this.saves = Objects.requireNonNull(saves, "saves");
            return this;
        }

        /** Sets the renderer; the engine sets its own (none on headless backends), tests may set a fake. */
        public Builder renderer(Renderer renderer) {
            this.renderer = Objects.requireNonNull(renderer, "renderer");
            return this;
        }

        /** The component registry: engine components, plus {@link EngineConfig#components}; tests may add more. */
        public ComponentRegistry components() {
            return components;
        }

        /** Sets the input bindings; the engine sets the game's file at boot, tests may set their own. */
        public Builder inputBindings(InputBindings bindings) {
            input.setBindings(Objects.requireNonNull(bindings, "bindings"));
            return this;
        }

        /** The engine's input implementation, driven by the engine in the phases. */
        DefaultInput inputState() {
            return input;
        }

        /** The seats, for tests that make up gamepads. */
        DefaultPlayerInputs seatState() {
            return playerInputs;
        }

        /** The engine's event bus implementation, flushed by the engine at the flush points. */
        DefaultEventBus eventBus() {
            return events;
        }

        /**
         * Registers a service under a type. Registration order is the lifecycle callback order; disposal runs
         * in reverse.
         *
         * @throws IllegalArgumentException if the type is already registered or the service is not an
         *     instance of it
         */
        public <T> Builder register(Class<T> type, T service) {
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(service, "service");
            if (!type.isInstance(service)) {
                throw new IllegalArgumentException(service.getClass().getName() + " is not a " + type.getName());
            }
            if (services.containsKey(type)) {
                throw new IllegalArgumentException("A service is already registered for " + type.getName());
            }
            services.put(type, service);
            return this;
        }

        /** The context's world flags (I-430), created with the builder (tests can preset flags). */
        public WorldFlags flags() {
            return flags;
        }

        public EngineContext build() {
            PrefabLibrary prefabs = assets == null ? null : new PrefabLibrary(components, assets, events);
            Audio sound = audio != null ? audio : assets == null ? null : new GdxAudio(assets);
            EngineContext context = new EngineContext(config, time, timers, tweens, events, input, playerInputs, assets,
                    prefabs, renderer, scenes, debug, sound, saves != null ? saves
                            : new FileSaveStore(new MemorySaveFiles(), config.saveSlots, config.saveVersion,
                                    System::currentTimeMillis), flags,
                    assets == null ? null : new Strings(assets, events, config.defaultLanguage, config.devMode),
                    services);
            scenes.attach(context);
            return context;
        }
    }
}
