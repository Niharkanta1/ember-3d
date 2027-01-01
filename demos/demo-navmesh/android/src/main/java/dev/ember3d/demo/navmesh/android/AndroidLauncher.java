package dev.ember3d.demo.navmesh.android;

import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Debug;
import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.demo.navmesh.NavDemoRun;
import dev.ember3d.demo.navmesh.NavMeshDemo;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Launches the navmesh demo on Android (OpenGL ES 3.0; F3-101). Debug and profile builds take the dev options as
 * extras: {@code adb shell am start --es run crowd --ei agents 50 --ef minutes 2 --ez exit true -n
 * dev.ember3d.demo.navmesh/.android.AndroidLauncher}, or {@code --es scene tower}; with
 * {@code --ei planEvery 1} all agents of a crowd plan in every step, with {@code --ez shortcuts false}
 * they look for no shorter ways. A run's lines are logged under {@code budget}
 * and appended to {@value #RUN_LINES} in the app's external files folder, which
 * {@code demos/demo-navmesh/dev/phone-budgets.sh} reads.
 */
public final class AndroidLauncher extends EmberAndroidLauncher {

    /** The file the runs' lines are appended to. */
    static final String RUN_LINES = "budget-runs.txt";
    /** A third of a crowd's agents plans in each step (F3-174). */
    private static final int PLAN_EVERY = 3;

    @Override
    protected EngineConfig config(boolean devMode) {
        NavMeshDemo.Options options = new NavMeshDemo.Options();
        options.planEvery = PLAN_EVERY;
        boolean profile = isProfile();
        if ((isDebuggable() || profile) && getIntent() != null) {
            options.planEvery = getIntent().getIntExtra("planEvery", PLAN_EVERY);
            options.shortcuts = getIntent().getBooleanExtra("shortcuts", true);
            if (getIntent().hasExtra("scene")) {
                options.scene = NavDemoRun.Kind.of(getIntent().getStringExtra("scene"));
            }
            if (getIntent().hasExtra("run")) {
                options.run = new NavDemoRun(NavDemoRun.Kind.of(getIntent().getStringExtra("run")),
                        getIntent().getIntExtra("agents", 50), getIntent().getFloatExtra("minutes", 0f),
                        getIntent().getBooleanExtra("exit", false), this::keepRunLines);
                options.collector = new Art();
            }
        }
        EngineConfig config = NavMeshDemo.config(devMode, options);
        if (profile) {
            config.debugOverlayInRelease = true;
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
            Bundle data = getPackageManager().getApplicationInfo(getPackageName(),
                    PackageManager.GET_META_DATA).metaData;
            return data != null && data.getBoolean("ember.profile", false);
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** Collections that stopped the game, as Android's runtime counts them. */
    private static final class Art implements NavMeshDemo.Collector {

        @Override
        public long count() {
            return number("art.gc.blocking-gc-count");
        }

        @Override
        public long millis() {
            return number("art.gc.blocking-gc-time");
        }

        private static long number(String stat) {
            String value = Debug.getRuntimeStat(stat);
            try {
                return value == null || value.isEmpty() ? 0L : Long.parseLong(value);
            } catch (NumberFormatException e) {
                return 0L;
            }
        }
    }
}
