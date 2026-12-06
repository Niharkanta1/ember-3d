package dev.ember3d.spike.s307.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.spike.s307.SpikeDemo;

/** Launches spike S3-07 on Android (OpenGL ES 3.0). */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        return SpikeDemo.config(devMode);
    }
}
