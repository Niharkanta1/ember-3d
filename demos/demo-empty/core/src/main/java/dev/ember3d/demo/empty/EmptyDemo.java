package dev.ember3d.demo.empty;

import dev.ember3d.app.EngineConfig;

/** The empty 3D scene demo's setup (F3-009), shared by the desktop and Android launchers. */
public final class EmptyDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-empty";

    private EmptyDemo() {
    }

    /** The configuration both launchers use; {@code devMode} shows the debug overlay at start. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.16f, 0.20f, 0.26f, 1f);
        config.debugOverlayVisibleAtStart = devMode;
        config.components = new DemoComponents();
        config.firstScene = EmptyScene::new;
        return config;
    }
}
