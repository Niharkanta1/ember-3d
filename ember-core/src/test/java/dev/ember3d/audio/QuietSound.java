package dev.ember3d.audio;

import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.AsyncLoad;
import dev.ember3d.audio.internal.GdxAudio;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * A {@link Sound} that plays nothing and allocates nothing (unlike a proxy), remembering which instances loop and
 * their last pan and volume (F3-032 tests). Instance IDs are counted from 1 and must stay below 4 096.
 */
final class QuietSound implements Sound {

    static final int MAX = 4_096;

    final boolean[] looping = new boolean[MAX];
    final float[] pan = new float[MAX];
    final float[] volume = new float[MAX];
    int plays;
    int loops;
    int stops;
    private long next = 1;

    /** A {@link GdxAudio} over these sounds by asset ID. */
    static GdxAudio audio(Map<String, QuietSound> sounds) {
        Map<String, QuietSound> map = new HashMap<>(sounds);
        return new GdxAudio(new Assets() {
            @Override
            public <T> T get(String id, Class<T> type) {
                QuietSound s = map.get(id);
                if (s == null) {
                    throw new IllegalArgumentException("Unknown asset id " + id);
                }
                return type.cast(s);
            }

            @Override
            public TextureRegion region(String id) {
                return null;
            }

            @Override
            public AsyncLoad loadGroup(String group) {
                return null;
            }

            @Override
            public void unloadGroup(String group) {
            }

            @Override
            public boolean isLoaded(String id) {
                return true;
            }

            @Override
            public boolean contains(String id) {
                return map.containsKey(id);
            }
        }, new Random(1));
    }

    int loopsRunning() {
        int n = 0;
        for (boolean b : looping) {
            n += b ? 1 : 0;
        }
        return n;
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
        plays++;
        return next(pan, volume, false);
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
        loops++;
        return next(pan, volume, true);
    }

    private long next(float p, float v, boolean loop) {
        int id = (int) (next++ % MAX);
        looping[id] = loop;
        pan[id] = p;
        volume[id] = v;
        return id;
    }

    @Override
    public void stop() {
        java.util.Arrays.fill(looping, false);
        stops++;
    }

    @Override
    public void pause() {
    }

    @Override
    public void resume() {
    }

    @Override
    public void dispose() {
    }

    @Override
    public void stop(long soundId) {
        looping[(int) soundId] = false;
        stops++;
    }

    @Override
    public void pause(long soundId) {
    }

    @Override
    public void resume(long soundId) {
    }

    @Override
    public void setLooping(long soundId, boolean looping) {
    }

    @Override
    public void setPitch(long soundId, float pitch) {
    }

    @Override
    public void setVolume(long soundId, float volume) {
        this.volume[(int) soundId] = volume;
    }

    @Override
    public void setPan(long soundId, float pan, float volume) {
        this.pan[(int) soundId] = pan;
        this.volume[(int) soundId] = volume;
    }
}
