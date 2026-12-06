package dev.ember3d.demo.spike;

import dev.ember3d.app.EngineConfig;

/** Spike S3-01 (gdx-gltf and cartoon shading), shared by the desktop and Android launchers. Kept as a demo. */
public final class SpikeDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "spike-s3-01";

    private SpikeDemo() {
    }

    /** The configuration both launchers use; {@code devMode} shows the debug overlay at start. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.55f, 0.72f, 0.88f, 1f);
        config.debugOverlayVisibleAtStart = devMode;
        config.components = new SpikeComponents();
        config.firstScene = SpikeScene::new;
        return config;
    }
}
