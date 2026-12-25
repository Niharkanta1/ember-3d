package dev.ember3d.spike.s314.android;

import android.os.Bundle;
import com.badlogic.gdx.backends.android.AndroidApplication;
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;
import dev.ember3d.android.EmberAndroidLauncher;
import dev.ember3d.spike.s314.EngineMood;
import dev.ember3d.spike.s314.Mood;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Runs spike S3-14 on a phone and writes its lines to {@code results.txt} in the app's own folder. */
public final class AndroidLauncher extends AndroidApplication {

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        File file = new File(getExternalFilesDir(null), "results.txt");
        file.delete();
        AndroidApplicationConfiguration config = EmberAndroidLauncher.defaultConfiguration();
        config.useWakelock = true;
        String shots = getIntent().getBooleanExtra("shots", false) ? getExternalFilesDir(null).getAbsolutePath() : "";
        float seconds = getIntent().getFloatExtra("seconds", 6f);
        if (getIntent().getBooleanExtra("engine", false)) {   // the finished parts of the engine
            initialize(new EngineMood(line -> write(file, line), seconds, getIntent().getIntExtra("minutes", 0), shots,
                    null, getIntent().hasExtra("only") ? getIntent().getStringExtra("only") : "",
                    android.os.Debug::threadCpuTimeNanos),
                    config);
            return;
        }
        initialize(new Mood(line -> write(file, line), seconds, shots), config);
    }

    private static void write(File file, String line) {
        try (FileWriter out = new FileWriter(file, true)) {
            out.write(line + "\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
