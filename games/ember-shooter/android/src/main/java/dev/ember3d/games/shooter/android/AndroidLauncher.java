package dev.ember3d.games.shooter.android;

import android.content.pm.PackageManager;
import android.os.Bundle;
import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import dev.ember3d.games.shooter.ShooterGame;

/**
 * Launches Ember Shooter on Android (OpenGL ES 3.0). Debug and profile builds take the dev options as extras (F3-044):
 * {@code adb shell am start --ei slot 2 --el seed 7 --ez fresh true -n ...}, also {@code walk} (rooms),
 * {@code continue}, {@code map} and {@code boss} (a phase, 1 to 3); the walk's result stays in the caption.
 */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        ShooterGame.Options options = new ShooterGame.Options();
        boolean profile = isProfile();
        if ((isDebuggable() || profile) && getIntent() != null) {
            options.walk = getIntent().getIntExtra("walk", 0);
            if (getIntent().hasExtra("seed")) {
                options.seed = getIntent().getLongExtra("seed", 0L);
            }
            options.fresh = getIntent().getBooleanExtra("fresh", false);
            options.resume = getIntent().getBooleanExtra("continue", false);
            options.map = getIntent().getBooleanExtra("map", false);
            options.boss = getIntent().getIntExtra("boss", 0);
            options.slot = getIntent().getIntExtra("slot", 1);
        }
        EngineConfig config = ShooterGame.config(devMode, options);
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

    @Override
    protected Scene mapScene(String map) {
        return ShooterGame.mapScene(map);
    }
}
