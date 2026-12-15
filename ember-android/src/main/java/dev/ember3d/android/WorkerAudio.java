package dev.ember3d.android;

import android.content.Context;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;
import com.badlogic.gdx.backends.android.DefaultAndroidAudio;
import com.badlogic.gdx.files.FileHandle;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** libGDX's Android audio with sound effects and music driven from one worker thread (ADR3-012). */
final class WorkerAudio extends DefaultAndroidAudio {

    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ember-audio");
        t.setDaemon(true);
        return t;
    });

    WorkerAudio(Context context, AndroidApplicationConfiguration config) {
        super(context, config);
    }

    @Override
    public Sound newSound(FileHandle file) {
        return new WorkerSound(super.newSound(file), this::run, System::nanoTime);
    }

    @Override
    public Music newMusic(FileHandle file) {
        return new WorkerMusic(super.newMusic(file), this::run);
    }

    private void run(Runnable call) {
        if (!worker.isShutdown()) {
            worker.execute(call);
        }
    }

    @Override
    public void dispose() {
        worker.shutdown();
        try {
            worker.awaitTermination(1, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        super.dispose();
    }
}
