package dev.ember3d.demo.world.android;

import android.content.pm.PackageManager;
import android.os.Bundle;
import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.demo.world.WorldDemo;

/**
 * Launches demo-world on Android (OpenGL ES 3.0). For the measurements (F3-043), debug and profile builds take the dev
 * options as extras: {@code adb shell am start --ei walk 50 --el seed 7 -n ...}; the walk's result stays in the
 * caption.
 */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        WorldDemo.Options options = new WorldDemo.Options();
        if ((isDebuggable() || isProfile()) && getIntent() != null) {
            options.walk = getIntent().getIntExtra("walk", 0);
            if (getIntent().hasExtra("seed")) {
                options.seed = getIntent().getLongExtra("seed", 0L);
            }
            options.fresh = getIntent().getBooleanExtra("fresh", false);
        }
        return WorldDemo.config(devMode, options);
    }

    /** Whether this is the profile build (F3-176), whose manifest says so. */
    private boolean isProfile() {
        try {
            Bundle data = getPackageManager()
                    .getApplicationInfo(getPackageName(), PackageManager.GET_META_DATA).metaData;
            return data != null && data.getBoolean("ember.profile", false);
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }
}
