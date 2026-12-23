package dev.ember3d.demo.levels.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import dev.ember3d.demo.levels.LevelsDemo;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Launches the editor demo on Android (OpenGL ES 3.0; F3-117). With {@code --ez measure true} it writes figures. */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        LevelsDemo.measure = getIntent() != null && getIntent().getBooleanExtra("measure", false);
        LevelsDemo.map = getIntent() == null ? null : getIntent().getStringExtra("map");
        File file = new File(getExternalFilesDir(null), "results.txt");
        file.delete();
        LevelsDemo.out = line -> {
            try (FileWriter writer = new FileWriter(file, true)) {
                writer.write(line + "\n");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        };
        return LevelsDemo.config(devMode);
    }

    @Override
    protected Scene mapScene(String map) {
        return LevelsDemo.mapScene(map);
    }
}
