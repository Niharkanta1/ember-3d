package dev.ember3d.demo.viewer;

import dev.ember3d.app.EngineConfig;

/** The Phase 1 viewer demo's setup (F3-022), shared by the desktop and Android launchers. */
public final class ViewerDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-viewer";

    private ViewerDemo() {
    }

    /** The configuration both launchers use; {@code devMode} shows the debug overlay at start. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.20f, 0.24f, 0.30f, 1f);
        config.debugOverlayVisibleAtStart = devMode;
        config.components = new ViewerComponents();
        config.defaultShader = "ember.toon";   // the cartoon look (ADR3-010)
        config.inputBindings = "input.viewer";   // click or tap: scorch; X or a double tap: shake
        config.firstScene = ViewerScene::new;
        return config;
    }
}
