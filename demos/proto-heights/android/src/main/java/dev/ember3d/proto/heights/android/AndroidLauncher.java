package dev.ember3d.proto.heights.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.proto.heights.ProtoHeights;

/** Launches the heights prototype on Android (OpenGL ES 3.0). */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        return ProtoHeights.config(devMode);
    }
}
