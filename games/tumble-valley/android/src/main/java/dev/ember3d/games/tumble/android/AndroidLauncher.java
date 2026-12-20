package dev.ember3d.games.tumble.android;

import android.content.pm.PackageManager;
import android.os.Bundle;
import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.games.tumble.TumbleGame;
import dev.ember3d.games.tumble.scene.DevRun;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Launches Tumble Valley on Android (OpenGL ES 3.0; F3-009). Debug and profile builds take the dev options as extras
 * (F3-091, F3-094): {@code adb shell am start --el seed 7 --es run fights --es level MEDIUM --ez exit true -n
 * dev.ember3d.games.tumble/.android.AndroidLauncher}, also {@code play}, {@code walk} (as {@code run walk}) and
 * {@code minutes} (a float); the runs' results are logged under {@code budget} (and the walk's under {@code walk}) and
 * appended to {@value #RUN_LINES} in the app's external files folder, which {@code adb} reads where logcat shows no
 * app lines ({@code games/tumble-valley/dev/phone-budgets.sh}).
 */
public final class AndroidLauncher extends EmberAndroidLauncher {

    /** The file the budget runs' lines are appended to (F3-094). */
    static final String RUN_LINES = "budget-runs.txt";

    @Override
    protected EngineConfig config(boolean devMode) {
        TumbleGame.Options options = new TumbleGame.Options();
        boolean profile = isProfile();
        if ((isDebuggable() || profile) && getIntent() != null) {
            if (getIntent().hasExtra("seed")) {
                options.seed = getIntent().getLongExtra("seed", 0L);
            }
            options.play = getIntent().getBooleanExtra("play", false);
            if (getIntent().getBooleanExtra("walk", false)) {
                options.run = DevRun.Kind.WALK;
            }
            if (getIntent().hasExtra("run")) {
                options.run = DevRun.Kind.of(getIntent().getStringExtra("run"));
            }
            options.level = DevRun.level(getIntent().getStringExtra("level"));
            options.minutes = getIntent().getFloatExtra("minutes", 0f);
            options.exitAfterRun = getIntent().getBooleanExtra("exit", false);
            options.keepRunLines = this::keepRunLines;
        }
        EngineConfig config = TumbleGame.config(devMode, options);
        if (profile) {
            config.debugOverlayInRelease = true;
            config.debugOverlayVisibleAtStart = true;
        }
        return config;
    }

    /** Appends a run's lines to {@link #RUN_LINES}. */
    private void keepRunLines(List<String> lines) {
        File folder = getExternalFilesDir(null);
        if (folder == null) {
            throw new IllegalStateException("no external files folder");
        }
        try (Writer out = new OutputStreamWriter(new FileOutputStream(new File(folder, RUN_LINES), true),
                StandardCharsets.UTF_8)) {
            for (String line : lines) {
                out.write(line);
                out.write('\n');
            }
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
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
