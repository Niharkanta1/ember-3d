package dev.ember3d.games.shooter.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.games.shooter.ShooterGame;

/**
 * Launches Ember Shooter on Android (OpenGL ES 3.0). Debug builds take the dev options as extras (F3-044):
 * {@code adb shell am start --ei slot 2 --el seed 7 --ez fresh true -n ...}, also {@code walk} (rooms),
 * {@code continue}, {@code map} and {@code boss} (a phase, 1 to 3); the walk's result stays in the caption.
 */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        ShooterGame.Options options = new ShooterGame.Options();
        if (isDebuggable() && getIntent() != null) {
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
        return ShooterGame.config(devMode, options);
    }
}
