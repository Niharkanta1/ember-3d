package dev.ember3d.spike.s307;

import dev.ember3d.app.EngineConfig;

/** Spike S3-07's setup (throwaway), shared by the desktop and Android launchers. */
public final class SpikeDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "spike-s3-07";

    private SpikeDemo() {
    }

    /** The configuration both launchers use; {@code devMode} shows the debug overlay at start. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.20f, 0.24f, 0.30f, 1f);
        config.debugOverlayVisibleAtStart = devMode;
        config.components = new SpikeComponents();
        config.defaultShader = "ember.toon";
        config.inputBindings = "input.spike";
        config.firstScene = SpikeScene::new;
        return config;
    }
}
