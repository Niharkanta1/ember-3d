package dev.ember3d.spike.s314.android;

import android.os.Bundle;
import com.badlogic.gdx.backends.android.AndroidApplication;
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;
import dev.ember3d.android.EmberAndroidLauncher;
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
        initialize(new Mood(line -> write(file, line), getIntent().getFloatExtra("seconds", 6f), shots), config);
    }

    private static void write(File file, String line) {
        try (FileWriter out = new FileWriter(file, true)) {
            out.write(line + "\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
