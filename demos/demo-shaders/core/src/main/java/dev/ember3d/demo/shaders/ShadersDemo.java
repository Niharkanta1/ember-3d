package dev.ember3d.demo.shaders;

import dev.ember3d.app.EngineConfig;

/** The shader demo's setup (ADR3-011), shared by the desktop and Android launchers. */
public final class ShadersDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-shaders";

    /** Starts with the effects (F3-120) instead of the models. */
    public static boolean effects;
    /** Starts with the trails and beams (F3-121). */
    public static boolean trails;
    /** Starts with the shaders that were made as graphs (F3-119). */
    public static boolean graphs;
    /** Starts with the effects, or the trails, and tells what more and more of them cost. */
    public static boolean measure;
    /** Where measured lines go. */
    public static java.util.function.Consumer<String> out = System.out::println;
    /** The CPU time of the thread that calls it; the clock when a launcher knows none. */
    public static java.util.function.LongSupplier cpuNanos = System::nanoTime;

    private ShadersDemo() {
    }

    /** The configuration both launchers use; {@code devMode} shows the debug overlay at start. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.55f, 0.72f, 0.88f, 1f);
        config.debugOverlayVisibleAtStart = devMode;
        config.components = new DemoComponents();
        config.defaultShader = "ember.toon";   // the cartoon look (ADR3-010); materials pick other shaders
        config.inputBindings = "input.demo";   // keys 1-6 and space or a tap switch post effects (F3-014)
        config.firstScene = () -> graphs ? new GraphsScene() : trails ? new TrailsScene() : effects || measure
                ? new EffectsScene()
                : new ModelScene();
        return config;
    }
}
