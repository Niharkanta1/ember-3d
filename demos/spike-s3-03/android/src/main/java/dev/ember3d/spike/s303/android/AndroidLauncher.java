package dev.ember3d.spike.s303.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.spike.s303.SpikeDemo;

/** Launches spike S3-03 on Android (OpenGL ES 3.0). */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        SpikeDemo.allocatedBytes = () -> Long.parseLong(
                android.os.Debug.getRuntimeStat("art.gc.bytes-allocated"));
        java.io.File file = new java.io.File(getExternalFilesDir(null), "results.txt");
        file.delete();
        SpikeDemo.out = line -> {
            try (java.io.FileWriter writer = new java.io.FileWriter(file, true)) {
                writer.write(line + "\n");
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        };
        return SpikeDemo.config(devMode);
    }
}
