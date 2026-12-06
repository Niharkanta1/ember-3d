package dev.ember3d.demo.shaders.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.demo.shaders.ShadersDemo;

/** Launches the shader demo on Android (OpenGL ES 3.0; F3-010). */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        return ShadersDemo.config(devMode);
    }
}
