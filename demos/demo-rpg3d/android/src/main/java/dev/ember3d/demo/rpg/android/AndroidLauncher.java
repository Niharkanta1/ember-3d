package dev.ember3d.demo.rpg.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import dev.ember3d.demo.rpg.RpgDemo;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Launches the RPG demo on Android (OpenGL ES 3.0; F3-137). {@code --es run fight} plays a script. */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        RpgDemo.run = getIntent() == null ? null : getIntent().getStringExtra("run");
        File file = new File(getExternalFilesDir(null), "results.txt");
        file.delete();
        RpgDemo.out = line -> {
            try (FileWriter writer = new FileWriter(file, true)) {
                writer.write(line + "\n");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        };
        return RpgDemo.config(devMode);
    }

    @Override
    protected Scene mapScene(String map) {
        return RpgDemo.mapScene(map);
    }
}
