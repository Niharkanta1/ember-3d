package dev.ember3d.demo.physics.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import dev.ember3d.demo.physics.PhysicsDemo;

/** Launches the physics demo on Android (OpenGL ES 3.0; F3-060). */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        return PhysicsDemo.config(devMode);
    }

    @Override
    protected Scene mapScene(String map) {
        return PhysicsDemo.mapScene(map);
    }
}
