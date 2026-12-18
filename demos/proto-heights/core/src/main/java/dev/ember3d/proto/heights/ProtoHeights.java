package dev.ember3d.proto.heights;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.proto.heights.scene.HeightsScene;

/** The prototype's setup, shared by the desktop and Android launchers. */
public final class ProtoHeights {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "proto-heights";

    private ProtoHeights() {
    }

    /** The configuration both launchers use. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.35f, 0.55f, 0.8f, 1f);
        config.components = new HeightsComponents();
        config.defaultShader = "ember.toon";
        config.inputBindings = "input.heights";
        config.saveFolder = NAME;
        config.firstScene = HeightsScene::new;
        return config;
    }
}
