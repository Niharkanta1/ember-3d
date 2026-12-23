package dev.ember3d.demo.strategy.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import dev.ember3d.demo.strategy.StrategyDemo;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Launches the strategy demo on Android (OpenGL ES 3.0; F3-151). {@code --es run match} plays a script. */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        StrategyDemo.run = getIntent() == null ? null : getIntent().getStringExtra("run");
        File file = new File(getExternalFilesDir(null), "results.txt");
        file.delete();
        StrategyDemo.out = line -> {
            try (FileWriter writer = new FileWriter(file, true)) {
                writer.write(line + "\n");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        };
        return StrategyDemo.config(devMode);
    }

    @Override
    protected Scene mapScene(String map) {
        return StrategyDemo.mapScene(map);
    }
}
