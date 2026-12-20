package dev.ember3d.games.tumble.android;

import android.content.pm.PackageManager;
import android.os.Bundle;
import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.games.tumble.TumbleGame;

/**
 * Launches Tumble Valley on Android (OpenGL ES 3.0; F3-009). Debug and profile builds take the dev options as extras
 * (F3-091): {@code adb shell am start --el seed 7 --ez walk true -n dev.ember3d.games.tumble/.android.AndroidLauncher},
 * also {@code play}; the walk's result is logged under {@code walk}.
 */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        TumbleGame.Options options = new TumbleGame.Options();
        boolean profile = isProfile();
        if ((isDebuggable() || profile) && getIntent() != null) {
            if (getIntent().hasExtra("seed")) {
                options.seed = getIntent().getLongExtra("seed", 0L);
            }
            options.play = getIntent().getBooleanExtra("play", false);
            options.walk = getIntent().getBooleanExtra("walk", false);
        }
        EngineConfig config = TumbleGame.config(devMode, options);
        if (profile) {
            config.debugOverlayInRelease = true;
            config.debugOverlayVisibleAtStart = true;
        }
        return config;
    }

    /** Whether this is the profile build (F3-052), whose manifest says so. */
    private boolean isProfile() {
        try {
            Bundle data = getPackageManager().getApplicationInfo(getPackageName(), PackageManager.GET_META_DATA).metaData;
            return data != null && data.getBoolean("ember.profile", false);
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }
}
