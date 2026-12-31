package dev.ember3d.demo.wilds.android;

import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.Scene;
import dev.ember3d.demo.wilds.WildsDemo;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Launches the Wilds demo on Android (OpenGL ES 3.0; F3-185). {@code --es run drive} plays a script. */
public final class AndroidLauncher extends EmberAndroidLauncher {

    @Override
    protected EngineConfig config(boolean devMode) {
        WildsDemo.run = getIntent() == null ? null : getIntent().getStringExtra("run");
        WildsDemo.memory = AndroidLauncher::residentBytes;
        File file = new File(getExternalFilesDir(null), "results.txt");
        file.delete();
        WildsDemo.out = line -> {
            try (FileWriter writer = new FileWriter(file, true)) {
                writer.write(line + "\n");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        };
        return WildsDemo.config(devMode);
    }

    /** What the program really holds, its natives and textures with it. */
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

    @Override
    protected Scene mapScene(String map) {
        return WildsDemo.mapScene(map);
    }
}
