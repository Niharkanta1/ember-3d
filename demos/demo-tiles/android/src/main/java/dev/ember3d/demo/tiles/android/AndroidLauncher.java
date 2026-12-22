package dev.ember3d.demo.tiles.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import dev.ember3d.demo.tiles.TilesDemo;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Launches the tiles demo on Android (OpenGL ES 3.0; F3-109). With {@code --ez measure true} it writes figures. */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        TilesDemo.memory = AndroidLauncher::residentBytes;
        TilesDemo.cpuNanos = android.os.Debug::threadCpuTimeNanos;
        TilesDemo.measure = getIntent() != null && getIntent().getBooleanExtra("measure", false);
        TilesDemo.map = getIntent() == null ? null : getIntent().getStringExtra("map");
        TilesDemo.dungeon = getIntent() == null ? -1L : getIntent().getIntExtra("dungeon", -1);
        File file = new File(getExternalFilesDir(null), "results.txt");
        file.delete();
        TilesDemo.out = line -> {
            try (FileWriter writer = new FileWriter(file, true)) {
                writer.write(line + "\n");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        };
        return TilesDemo.config(devMode);
    }

    @Override
    protected Scene mapScene(String map) {
        return TilesDemo.mapScene(map);
    }

    private static long residentBytes() {
        try (BufferedReader in = new BufferedReader(new FileReader("/proc/self/status"))) {
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                if (line.startsWith("VmRSS:")) {
                    return Long.parseLong(line.replaceAll("[^0-9]", "")) * 1024L;
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return 0L;
    }
}
