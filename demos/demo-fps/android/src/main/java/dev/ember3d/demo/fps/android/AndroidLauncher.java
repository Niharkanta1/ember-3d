package dev.ember3d.demo.fps.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import dev.ember3d.demo.fps.FpsDemo;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Launches the first-person demo on Android (OpenGL ES 3.0; F3-131). {@code --es run fight} plays a script. */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        FpsDemo.run = getIntent() == null ? null : getIntent().getStringExtra("run");
        File file = new File(getExternalFilesDir(null), "results.txt");
        file.delete();
        FpsDemo.out = line -> {
            try (FileWriter writer = new FileWriter(file, true)) {
                writer.write(line + "\n");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        };
        return FpsDemo.config(devMode);
    }

    @Override
    protected Scene mapScene(String map) {
        return FpsDemo.mapScene(map);
    }
}
