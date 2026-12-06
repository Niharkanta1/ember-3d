package dev.ember3d.demo.arena;

import dev.ember3d.app.EngineConfig;

/** demo-arena's setup (F3-033), shared by the desktop and Android launchers. */
public final class ArenaDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "demo-arena";

    private ArenaDemo() {
    }

    /** The configuration both launchers use; {@code devMode} shows the debug overlay at start. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.16f, 0.19f, 0.25f, 1f);
        config.debugOverlayVisibleAtStart = devMode;
        config.components = new ArenaComponents();
        config.defaultShader = "ember.toon";
        config.inputBindings = "input.arena";
        config.firstScene = ArenaScene::new;
        return config;
    }
}
