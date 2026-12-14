package dev.ember3d.spike.s308;

import dev.ember3d.app.EngineConfig;

/** Spike S3-08's setup (throwaway), shared by the desktop and Android launchers. */
public final class SpikeDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "spike-s3-08";

    private SpikeDemo() {
    }

    /** The configuration both launchers use; {@code devMode} shows the debug overlay at start. */
    /** F3-036: {@code -Ds308.noCulling=true} on desktop runs with view culling off, for comparison. */
    static final boolean VIEW_CULLING = !Boolean.getBoolean("s308.noCulling");

    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.16f, 0.18f, 0.22f, 1f);
        config.debugOverlayVisibleAtStart = devMode;
        config.components = new SpikeComponents();
        config.defaultShader = "ember.toon";
        config.inputBindings = "input.spike";
        config.firstScene = SpikeScene::new;
        config.viewCulling = VIEW_CULLING;
        return config;
    }
}
