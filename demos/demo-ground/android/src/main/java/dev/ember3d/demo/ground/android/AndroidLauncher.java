package dev.ember3d.demo.ground.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.demo.ground.GroundDemo;

/** Launches the generated ground demo on Android (OpenGL ES 3.0; F3-078). */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        return GroundDemo.config(devMode);
    }
}
