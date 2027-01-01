package dev.ember3d.demo.coop.android;

import android.content.Intent;
import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.demo.coop.CoopDemo;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Launches the co-op demo on Android (OpenGL ES 3.0; F3-182). {@code --es run measure-2} measures scripted people,
 * {@code split-2} with a part of the screen for each, {@code play-2} plays a whole game; the results go to
 * {@code results.txt} in the app's external files folder, which {@code tools/dev-scripts/phone-coop.sh} reads. More to
 * try: {@code --ei enemies 15}, {@code --ez plain true} without the see-through window, {@code --ef seconds 20}.
 */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        CoopDemo.Options options = new CoopDemo.Options();
        Intent intent = getIntent();
        String run = intent == null ? null : intent.getStringExtra("run");
        if (run != null) {
            options.auto = true;
            options.exit = true;
            options.measure = !run.startsWith("play");
            options.split = run.startsWith("split");
            options.players = Integer.parseInt(run.substring(run.indexOf('-') + 1));
            options.seconds = intent.getFloatExtra("seconds", 40f);
            options.enemies = intent.getIntExtra("enemies", 0);
            options.plain = intent.getBooleanExtra("plain", false);
            options.keep = this::keep;
        }
        return CoopDemo.config(devMode, options);
    }

    private void keep(List<String> lines) {
        File folder = getExternalFilesDir(null);
        if (folder == null) {
            return;
        }
        try (FileOutputStream out = new FileOutputStream(new File(folder, "results.txt"))) {
            out.write((String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }
}
