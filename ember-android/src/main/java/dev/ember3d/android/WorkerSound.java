package dev.ember3d.android;

import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.utils.LongMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;

/**
 * A sound whose calls run on the audio worker (ADR3-012), because playing one blocks for milliseconds on some phones.
 * {@link #play} and {@link #loop} return an ID at once, which the worker maps to the real instance.
 */
final class WorkerSound implements Sound {

    /** The same sound asked for again within this time is not played again. */
    static final long REPEAT_NANOS = 25_000_000L;
    /** Started instances remembered for later calls; the oldest are forgotten. */
    static final int REMEMBERED = 32;

    /** IDs are unique over all sounds, as libGDX's are. */
    private static final AtomicLong NEXT = new AtomicLong(1);

    private final Sound sound;
    private final Executor worker;
    private final LongSupplier clock;
    private boolean played;
    private long lastPlay;

    // the worker's
    private final LongMap<Long> real = new LongMap<>();
    private final long[] order = new long[REMEMBERED];
    private int at;

    WorkerSound(Sound sound, Executor worker, LongSupplier clock) {
        this.sound = sound;
        this.worker = worker;
        this.clock = clock;
    }

    private long start(LongSupplier starter) {
        long id = NEXT.getAndIncrement();
        worker.execute(() -> {
            long instance = starter.getAsLong();
            if (instance == -1) {
                return;
            }
            real.remove(order[at]);
            order[at] = id;
            at = (at + 1) % REMEMBERED;
            real.put(id, instance);
        });
        return id;
    }

    /** Runs {@code call} with the real instance, if the worker still knows it. */
    private void with(long id, LongConsumer call) {
        worker.execute(() -> {
            Long instance = real.get(id);
            if (instance != null) {
                call.accept(instance);
            }
        });
    }

    @Override
    public long play() {
        return play(1f, 1f, 0f);
    }

    @Override
    public long play(float volume) {
        return play(volume, 1f, 0f);
    }

    @Override
    public long play(float volume, float pitch, float pan) {
        long now = clock.getAsLong();
        if (played && now - lastPlay < REPEAT_NANOS) {
            return NEXT.getAndIncrement();   // an ID of nothing: later calls for it do nothing
        }
        played = true;
        lastPlay = now;
        return start(() -> sound.play(volume, pitch, pan));
    }

    @Override
    public long loop() {
        return loop(1f, 1f, 0f);
    }

    @Override
    public long loop(float volume) {
        return loop(volume, 1f, 0f);
    }

    @Override
    public long loop(float volume, float pitch, float pan) {
        return start(() -> sound.loop(volume, pitch, pan));
    }

    @Override
    public void stop() {
        worker.execute(sound::stop);
    }

    @Override
    public void pause() {
        worker.execute(sound::pause);
    }

    @Override
    public void resume() {
        worker.execute(sound::resume);
    }

    @Override
    public void dispose() {
        worker.execute(sound::dispose);
    }

    @Override
    public void stop(long id) {
        with(id, sound::stop);
    }

    @Override
    public void pause(long id) {
        with(id, sound::pause);
    }

    @Override
    public void resume(long id) {
        with(id, sound::resume);
    }

    @Override
    public void setLooping(long id, boolean looping) {
        with(id, i -> sound.setLooping(i, looping));
    }

    @Override
    public void setPitch(long id, float pitch) {
        with(id, i -> sound.setPitch(i, pitch));
    }

    @Override
    public void setVolume(long id, float volume) {
        with(id, i -> sound.setVolume(i, volume));
    }

    @Override
    public void setPan(long id, float pan, float volume) {
        with(id, i -> sound.setPan(i, pan, volume));
    }
}
