package dev.ember3d.demo.racing.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import dev.ember3d.demo.racing.RacingDemo;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Launches the racing demo on Android (OpenGL ES 3.0; F3-142). {@code --es run pass} plays a script. */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        RacingDemo.run = getIntent() == null ? null : getIntent().getStringExtra("run");
        File file = new File(getExternalFilesDir(null), "results.txt");
        file.delete();
        RacingDemo.out = line -> {
            try (FileWriter writer = new FileWriter(file, true)) {
                writer.write(line + "\n");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        };
        return RacingDemo.config(devMode);
    }

    @Override
    protected Scene mapScene(String map) {
        return RacingDemo.mapScene(map);
    }
}
