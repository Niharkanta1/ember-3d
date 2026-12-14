package dev.ember3d.spike.s308.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.spike.s308.SpikeDemo;

/** Launches spike S3-08 on Android (OpenGL ES 3.0). */
public final class AndroidLauncher extends EmberAndroidLauncher {

    /** F3-036: {@code adb shell am start --ez noCulling true -n ...} runs with view culling off, for comparison. */
    @Override
    protected EngineConfig config(boolean devMode) {
        if (getIntent() != null && getIntent().getBooleanExtra("noCulling", false)) {
            System.setProperty("s308.noCulling", "true");   // read when SpikeDemo is first used, just below
        }
        return SpikeDemo.config(devMode);
    }
}
