package dev.ember3d.demo.spike.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.demo.spike.SpikeDemo;

/** Launches spike S3-01 on Android (OpenGL ES 3.0; F3-009). */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        return SpikeDemo.config(devMode);
    }
}
