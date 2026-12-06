package dev.ember3d.demo.viewer.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.demo.viewer.ViewerDemo;

/** Launches the Phase 1 viewer demo on Android (OpenGL ES 3.0; F3-022). */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        return ViewerDemo.config(devMode);
    }
}
