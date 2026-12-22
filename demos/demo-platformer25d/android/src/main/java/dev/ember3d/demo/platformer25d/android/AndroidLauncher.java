package dev.ember3d.demo.platformer25d.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import dev.ember3d.demo.platformer25d.Platformer25dDemo;

/** Launches the side-view platformer on Android (OpenGL ES 3.0; F3-070). */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        return Platformer25dDemo.config(devMode);
    }

    @Override
    protected Scene mapScene(String map) {
        return Platformer25dDemo.mapScene(map);
    }
}
