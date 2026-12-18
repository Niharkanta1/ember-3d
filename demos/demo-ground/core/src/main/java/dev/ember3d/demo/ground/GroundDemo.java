package dev.ember3d.demo.ground;

import dev.ember3d.app.EngineConfig;

/** The generated ground demo's setup (F3-078), shared by the desktop and Android launchers. */
public final class GroundDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-ground";

    private GroundDemo() {
    }

    /** The configuration both launchers use; {@code devMode} shows the debug overlay at start. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.55f, 0.70f, 0.85f, 1f);
        config.debugOverlayVisibleAtStart = devMode;
        config.components = new GroundDemoComponents();
        config.defaultShader = "ember.toon";
        config.inputBindings = "input.ground";   // WASD or the stick: walk; R: back to the camp; M: measure
        config.firstScene = GroundScene::new;
        return config;
    }
}
