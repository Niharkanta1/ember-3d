package dev.ember3d.android;

import com.badlogic.gdx.audio.Music;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Music whose calls run on the audio worker (ADR3-012): starting, stopping and fading a track calls the system's media
 * service, which blocks for milliseconds on some phones. The getters answer from what was asked for last, except
 * {@link #getPosition()}, which asks the player.
 */
final class WorkerMusic implements Music {

    private final Music music;
    private final Executor worker;
    private final AtomicBoolean volumeQueued = new AtomicBoolean();
    private volatile float volume = 1f;
    private volatile boolean playing;
    private boolean looping;

    WorkerMusic(Music music, Executor worker) {
        this.music = music;
        this.worker = worker;
    }

    @Override
    public void play() {
        playing = true;
        worker.execute(music::play);
    }

    @Override
    public void pause() {
        playing = false;
        worker.execute(music::pause);
    }

    @Override
    public void stop() {
        playing = false;
        worker.execute(music::stop);
    }

    @Override
    public boolean isPlaying() {
        return playing;
    }

    @Override
    public void setLooping(boolean looping) {
        this.looping = looping;
        worker.execute(() -> music.setLooping(looping));
    }

    @Override
    public boolean isLooping() {
        return looping;
    }

    /** A fade asks every frame: the worker sets the newest value and skips the ones it was too slow for. */
    @Override
    public void setVolume(float volume) {
        this.volume = volume;
        if (volumeQueued.compareAndSet(false, true)) {
            worker.execute(() -> {
                volumeQueued.set(false);
                music.setVolume(this.volume);
            });
        }
    }

    @Override
    public float getVolume() {
        return volume;
    }

    @Override
    public void setPan(float pan, float volume) {
        this.volume = volume;
        worker.execute(() -> music.setPan(pan, volume));
    }

    @Override
    public void setPosition(float position) {
        worker.execute(() -> music.setPosition(position));
    }

    @Override
    public float getPosition() {
        return music.getPosition();
    }

    @Override
    public void dispose() {
        playing = false;
        worker.execute(music::dispose);
    }

    @Override
    public void setOnCompletionListener(OnCompletionListener listener) {
        worker.execute(() -> music.setOnCompletionListener(m -> {
            playing = false;
            if (listener != null) {
                listener.onCompletion(this);
            }
        }));
    }
}
