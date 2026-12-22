package dev.ember3d.demo.platformer3d.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import dev.ember3d.demo.platformer3d.Platformer3dDemo;

/** Launches the third-person platformer on Android (OpenGL ES 3.0; F3-071). */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        return Platformer3dDemo.config(devMode);
    }

    @Override
    protected Scene mapScene(String map) {
        return Platformer3dDemo.mapScene(map);
    }
}
