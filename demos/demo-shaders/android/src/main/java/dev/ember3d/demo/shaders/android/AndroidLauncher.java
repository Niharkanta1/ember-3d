package dev.ember3d.demo.shaders.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.demo.shaders.ShadersDemo;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Launches the shader demo on Android (OpenGL ES 3.0; F3-010). {@code --ez effects true} starts with the particle
 * effects, {@code --ez trails true} with trails and beams, {@code --ez graphs true} with the
 * shader graphs; with {@code --ez measure true} figures about effects and trails go to {@code results.txt}.
 */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        ShadersDemo.effects = getIntent() != null && getIntent().getBooleanExtra("effects", false);
        ShadersDemo.trails = getIntent() != null && getIntent().getBooleanExtra("trails", false);
        ShadersDemo.graphs = getIntent() != null && getIntent().getBooleanExtra("graphs", false);
        ShadersDemo.measure = getIntent() != null && getIntent().getBooleanExtra("measure", false);
        ShadersDemo.cpuNanos = android.os.Debug::threadCpuTimeNanos;
        File file = new File(getExternalFilesDir(null), "results.txt");
        file.delete();
        ShadersDemo.out = line -> {
            try (FileWriter writer = new FileWriter(file, true)) {
                writer.write(line + "\n");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        };
        return ShadersDemo.config(devMode);
    }
}
