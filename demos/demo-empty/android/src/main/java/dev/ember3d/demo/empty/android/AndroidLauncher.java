package dev.ember3d.demo.empty.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.demo.empty.EmptyDemo;

/** Launches the empty 3D scene demo on Android (OpenGL ES 3.0; F3-009). */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        return EmptyDemo.config(devMode);
    }
}
