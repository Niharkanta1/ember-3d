package dev.ember3d.audio.internal;

import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.LongArray;
import com.badlogic.gdx.utils.Pool;
import dev.ember3d.assets.Assets;
import dev.ember3d.audio.Audio;
import dev.ember3d.audio.AudioCategory;
import dev.ember3d.core.Log;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;

/**
 * The engine's {@link Audio} over libGDX {@link Sound} and {@link Music} from the asset service (F-011, I-210), with
 * sounds placed in the world (F3-032). Every frame the engine calls {@link #setCamera(Camera)} and then
 * {@link #update(float)} with the real (unscaled) delta; it calls {@link #suspend()} / {@link #resume()} with the app,
 * {@link #release(String)} before an asset is unloaded and {@link #stopAll()} at shutdown.
 *
 * <p>Instance IDs are global in libGDX's backends (OpenAL sources on desktop, one {@code SoundPool} on Android), so
 * {@link #stop(long)} of a one-shot asks every sound used so far.
 */
public final class GdxAudio implements Audio {

    private static final Log LOG = Log.get("audio");

    /** One music track and its fade. */
    private static final class Track {
        final String id;
        final Music music;
        float fade;
        float fadeSpeed;   // fade units per second; negative while fading out
        private float setVolume = -1f;

        Track(String id, Music music) {
            this.id = id;
            this.music = music;
        }

        /** Only when it changed: on Android the call goes to the system's media service and can block (F3-052). */
        void setVolume(float volume) {
            if (volume != setVolume) {
                setVolume = volume;
                music.setVolume(volume);
            }
        }
    }

    /** A loop started with {@link #loopAt}. */
    private static final class Loop {
        String id;
        Sound sound;
        long instance;
        float x;
        float y;
        float z;
        float volume;
        float pitch;
        boolean tethered;
        boolean moved;
    }

    private static final class Ear {
        float x;
        float y;
        float z;
        float rightX = 1f;
        float rightY;
        float rightZ;

        float distance2(float px, float py, float pz) {
            return (px - x) * (px - x) + (py - y) * (py - y) + (pz - z) * (pz - z);
        }
    }

    /** Beyond this the camera's ground point is not used as the listener. */
    private static final float MAX_GROUND_DISTANCE = 100f;
    /** A camera looking down at least this steeply (direction y below minus this) hears from its ground point. */
    private static final float LOOKING_DOWN = 0.25f;

    private final Assets assets;
    private final Random random;
    private final float[] volumes = {1f, 1f, 1f};
    private final Map<String, Integer> limits = new HashMap<>();
    private final Map<String, LongArray> instances = new HashMap<>();
    private final Map<String, Sound> used = new LinkedHashMap<>();
    private final Set<String> clampWarned = new HashSet<>();
    private Track current;
    private Track fadingOut;
    private boolean pausedByGame;
    private boolean suspended;
    private final Array<Loop> loops = new Array<>(false, 16);
    private final Pool<Loop> loopPool = new Pool<>() {
        @Override
        protected Loop newObject() {
            return new Loop();
        }
    };
    private final Map<String, float[]> distances = new HashMap<>();
    private float defaultNear = 4f;
    private float defaultFar = 30f;
    private boolean manualListener;
    /** Who hears: the first {@link #earCount}. */
    private final Ear[] ears = {new Ear(), new Ear(), new Ear(), new Ear()};
    private int earCount = 1;
    /** Null for the renderer's. */
    private Camera[] cameras;
    /** The last {@link #place} result. */
    private float placedGain;
    private float placedPan;

    public GdxAudio(Assets assets) {
        this(assets, new Random());
    }

    /** For tests: a seeded random for {@link #playVaried}. */
    public GdxAudio(Assets assets, Random random) {
        this.assets = Objects.requireNonNull(assets, "assets");
        this.random = Objects.requireNonNull(random, "random");
    }

    // ---- sounds ----

    @Override
    public long play(String soundId) {
        return play(soundId, 1f, 1f, 0f);
    }

    @Override
    public long play(String soundId, float volume, float pitch, float pan) {
        Sound sound = assets.get(soundId, Sound.class);
        float v = clamp("volume", volume, 0f, 1f) * volumes[0] * volumes[2];
        float p = clamp("pitch", pitch, 0.5f, 2f);
        float n = clamp("pan", pan, -1f, 1f);
        if (v <= 0f || suspended) {
            return -1;
        }
        long id = sound.play(v, p, n);
        used.put(soundId, sound);
        if (id == -1) {
            return -1;
        }
        int limit = limits.getOrDefault(soundId, 0);
        if (limit > 0) {
            LongArray list = instances.get(soundId);   // no capturing lambda: positional sounds play every frame
            if (list == null) {
                list = new LongArray(true, limit + 1);
                instances.put(soundId, list);
            }
            list.add(id);
            while (list.size > limit) {
                sound.stop(list.removeIndex(0));   // the oldest instance makes room
            }
        }
        return id;
    }

    @Override
    public long playVaried(String soundId, float variation) {
        float v = MathUtils.clamp(variation, 0f, 1f);
        float pitch = 1f + (random.nextFloat() * 2f - 1f) * v;
        float volume = Math.min(1f, 1f + (random.nextFloat() * 2f - 1f) * v);
        return play(soundId, volume, pitch, 0f);
    }

    @Override
    public long playAt(String soundId, float x, float y, float z) {
        return playAt(soundId, x, y, z, 1f, 1f);
    }

    @Override
    public long playAt(String soundId, float x, float y, float z, float volume, float pitch) {
        float v = clamp("volume", volume, 0f, 1f);
        place(soundId, x, y, z);
        if (placedGain <= 0f) {
            return -1;   // beyond far: not played
        }
        return play(soundId, v * placedGain, pitch, placedPan);
    }

    @Override
    public long loopAt(String soundId, float x, float y, float z, float volume, float pitch) {
        Sound sound = assets.get(soundId, Sound.class);
        float v = clamp("volume", volume, 0f, 1f);
        float p = clamp("pitch", pitch, 0.5f, 2f);
        if (suspended) {
            return -1;
        }
        place(soundId, x, y, z);
        long id = sound.loop(v * placedGain * volumes[0] * volumes[2], p, placedPan);
        used.put(soundId, sound);
        if (id == -1) {
            return -1;
        }
        Loop loop = loopPool.obtain();
        loop.id = soundId;
        loop.sound = sound;
        loop.instance = id;
        loop.x = x;
        loop.y = y;
        loop.z = z;
        loop.volume = v;
        loop.pitch = p;
        loop.tethered = false;
        loop.moved = false;
        loops.add(loop);
        return id;
    }

    @Override
    public void setSoundPosition(long instance, float x, float y, float z) {
        Loop loop = loop(instance);
        if (loop != null) {
            loop.x = x;
            loop.y = y;
            loop.z = z;
            loop.moved = true;
        }
    }

    @Override
    public void setLoop(long instance, float volume, float pitch) {
        Loop loop = loop(instance);
        if (loop == null) {
            return;
        }
        float louder = MathUtils.clamp(volume, 0f, 1f);
        if (louder != loop.volume) {
            loop.volume = louder;
            loop.moved = true;
        }
        float higher = MathUtils.clamp(pitch, 0.5f, 2f);
        if (higher != loop.pitch) {
            loop.pitch = higher;
            loop.sound.setPitch(instance, higher);
        }
    }

    @Override
    public void stop(long instance) {
        if (instance == -1) {
            return;
        }
        Loop loop = loop(instance);
        if (loop != null) {
            loop.sound.stop(instance);
            loops.removeValue(loop, true);
            loopPool.free(loop);
            return;
        }
        for (Sound sound : used.values()) {
            sound.stop(instance);   // a one-shot: instance IDs are global in the backends
        }
    }

    @Override
    public boolean isLooping(long instance) {
        return loop(instance) != null;
    }

    @Override
    public void tether(long instance) {
        Loop loop = loop(instance);
        if (loop != null) {
            loop.tethered = true;
            loop.moved = true;   // the frame it was started in counts as moved
        }
    }

    @Override
    public void setDefaultDistances(float near, float far) {
        checkDistances(near, far);
        defaultNear = near;
        defaultFar = far;
    }

    @Override
    public void setDistances(String soundId, float near, float far) {
        Objects.requireNonNull(soundId, "soundId");
        checkDistances(near, far);
        distances.put(soundId, new float[] {near, far});
    }

    private static void checkDistances(float near, float far) {
        if (!(near >= 0f) || !(far > near) || Float.isInfinite(far)) {
            throw new IllegalArgumentException("Sound distances need 0 <= near < far (were near " + near + ", far "
                    + far + ")");
        }
    }

    @Override
    public void setListener(float x, float y, float z, float rightX, float rightY, float rightZ) {
        manualListener = true;
        cameras = null;
        earCount = 1;
        ears[0].x = x;
        ears[0].y = y;
        ears[0].z = z;
        setRight(ears[0], rightX, rightY, rightZ);
    }

    @Override
    public void listenFromCamera() {
        manualListener = false;
        cameras = null;
        earCount = 1;
    }

    @Override
    public void listenFrom(Camera... cameras) {
        if (cameras.length < 1 || cameras.length > ears.length) {
            throw new IllegalArgumentException("Between 1 and " + ears.length + " cameras can hear, not "
                    + cameras.length);
        }
        manualListener = false;
        this.cameras = cameras.clone();
        earCount = cameras.length;
        for (int i = 0; i < earCount; i++) {
            hear(ears[i], cameras[i]);
        }
    }

    private static void setRight(Ear ear, float x, float y, float z) {
        float length = (float) Math.sqrt(x * x + y * y + z * z);
        if (length > 1e-6f) {
            ear.rightX = x / length;
            ear.rightY = y / length;
            ear.rightZ = z / length;
        } else {
            ear.rightX = 1f;
            ear.rightY = 0f;
            ear.rightZ = 0f;
        }
    }

    /** Gain (0..1) and pan of a sound at a point, from the listener, into {@link #placedGain} / {@link #placedPan}. */
    private void place(String soundId, float x, float y, float z) {
        float near = defaultNear;
        float far = defaultFar;
        float[] d = distances.get(soundId);
        if (d != null) {
            near = d[0];
            far = d[1];
        }
        Ear ear = ears[0];
        for (int i = 1; i < earCount; i++) {
            if (ears[i].distance2(x, y, z) < ear.distance2(x, y, z)) {
                ear = ears[i];
            }
        }
        float dx = x - ear.x;
        float dy = y - ear.y;
        float dz = z - ear.z;
        float distance = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (!(distance < far)) {   // beyond far, or NaN
            placedGain = 0f;
            placedPan = 0f;
            return;
        }
        placedGain = distance <= near ? 1f : (far - distance) / (far - near);
        if (distance < 1e-4f) {
            placedPan = 0f;
            return;
        }
        float side = (dx * ear.rightX + dy * ear.rightY + dz * ear.rightZ) / distance;
        float closeness = near > 0f ? Math.min(1f, distance / near) : 1f;
        placedPan = MathUtils.clamp(side * closeness, -1f, 1f);
    }

    private Loop loop(long instance) {
        if (instance == -1) {
            return null;
        }
        for (int i = 0; i < loops.size; i++) {
            Loop loop = loops.get(i);
            if (loop.instance == instance) {
                return loop;
            }
        }
        return null;
    }

    private void removeLoops(String soundId) {
        for (int i = loops.size - 1; i >= 0; i--) {
            Loop loop = loops.get(i);
            if (soundId == null || loop.id.equals(soundId)) {
                loops.removeIndex(i);
                loopPool.free(loop);
            }
        }
    }

    @Override
    public void stop(String soundId) {
        assets.get(soundId, Sound.class).stop();
        removeLoops(soundId);
        LongArray list = instances.get(soundId);
        if (list != null) {
            list.clear();
        }
    }

    @Override
    public void setLimit(String soundId, int maxInstances) {
        if (maxInstances < 0) {
            throw new IllegalArgumentException("maxInstances must be >= 0 (was " + maxInstances + ")");
        }
        if (maxInstances == 0) {
            limits.remove(soundId);
            instances.remove(soundId);
        } else {
            limits.put(soundId, maxInstances);
        }
    }

    // ---- music ----

    @Override
    public void playMusic(String musicId, float fadeSeconds) {
        playMusic(musicId, fadeSeconds, true);
    }

    @Override
    public void playMusic(String musicId, float fadeSeconds, boolean loop) {
        if (current != null && current.id.equals(musicId)) {
            return;   // already playing
        }
        Music music = assets.get(musicId, Music.class);
        finishFadeOut();
        if (current != null) {
            fadeOut(current, fadeSeconds);
        }
        Track track = new Track(musicId, music);
        if (fadeSeconds > 0f) {
            track.fade = 0f;
            track.fadeSpeed = 1f / fadeSeconds;
        } else {
            track.fade = 1f;
        }
        music.setLooping(loop);
        current = track;
        applyMusicVolume();
        if (!pausedByGame && !suspended) {
            music.play();
        }
    }

    @Override
    public void stopMusic(float fadeSeconds) {
        if (current == null) {
            return;
        }
        finishFadeOut();
        fadeOut(current, fadeSeconds);
        current = null;
    }

    private void fadeOut(Track track, float fadeSeconds) {
        if (fadeSeconds <= 0f) {
            track.music.stop();
        } else {
            track.fadeSpeed = -1f / fadeSeconds;
            fadingOut = track;
        }
    }

    private void finishFadeOut() {
        if (fadingOut != null) {
            fadingOut.music.stop();
            fadingOut = null;
        }
    }

    @Override
    public void pauseMusic() {
        pausedByGame = true;
        pauseTracks();
    }

    @Override
    public void resumeMusic() {
        pausedByGame = false;
        if (!suspended) {
            playTracks();
        }
    }

    @Override
    public String currentMusic() {
        return current == null ? null : current.id;
    }

    // ---- volumes ----

    @Override
    public void setVolume(AudioCategory category, float volume) {
        volumes[category.ordinal()] = clamp(category.name().toLowerCase(Locale.ROOT) + " volume", volume, 0f,
                1f);
        applyMusicVolume();
    }

    @Override
    public float volume(AudioCategory category) {
        return volumes[category.ordinal()];
    }

    // ---- engine hooks ----

    /**
     * Advances fades by the real (unscaled) frame delta (frozen while the game paused the music), then the loops: a
     * tethered loop not moved since the last update stops; the others get their gain and pan from the listener. Does
     * nothing while suspended.
     */
    public void update(float realDelta) {
        if (suspended) {
            return;
        }
        if (!pausedByGame) {
            updateFades(realDelta);
        }
        updateLoops();
    }

    private void updateFades(float realDelta) {
        if (current != null && current.fadeSpeed != 0f) {
            current.fade = Math.min(1f, current.fade + current.fadeSpeed * realDelta);
            if (current.fade >= 1f) {
                current.fadeSpeed = 0f;
            }
        }
        if (fadingOut != null) {
            fadingOut.fade += fadingOut.fadeSpeed * realDelta;
            if (fadingOut.fade <= 0f) {
                fadingOut.music.stop();
                fadingOut = null;
            }
        }
        applyMusicVolume();
    }

    private void updateLoops() {
        float base = volumes[0] * volumes[2];
        for (int i = loops.size - 1; i >= 0; i--) {
            Loop loop = loops.get(i);
            if (loop.tethered && !loop.moved) {
                loop.sound.stop(loop.instance);   // its owner is gone
                loops.removeIndex(i);
                loopPool.free(loop);
                continue;
            }
            loop.moved = false;
            place(loop.id, loop.x, loop.y, loop.z);
            loop.sound.setPan(loop.instance, placedPan, loop.volume * placedGain * base);
        }
    }

    /**
     * The listener from the renderer's camera, each frame before {@link #update(float)}; ignored while a game set
     * the listener. A camera looking down hears from the point on the ground (y = 0) it looks at, up to 100 m away;
     * otherwise from its position. Right is direction × up.
     */
    public void setCamera(Camera camera) {
        if (manualListener) {
            return;
        }
        for (int i = 0; i < earCount; i++) {
            Camera from = cameras == null ? camera : cameras[i];
            if (from != null) {
                hear(ears[i], from);
            }
        }
    }

    private static void hear(Ear ear, Camera camera) {
        Vector3 p = camera.position;
        Vector3 d = camera.direction;
        ear.x = p.x;
        ear.y = p.y;
        ear.z = p.z;
        if (d.y < -LOOKING_DOWN) {
            float t = -p.y / d.y;
            if (t >= 0f && t <= MAX_GROUND_DISTANCE) {
                ear.x = p.x + d.x * t;
                ear.y = 0f;
                ear.z = p.z + d.z * t;
            }
        }
        Vector3 u = camera.up;
        setRight(ear, d.y * u.z - d.z * u.y, d.z * u.x - d.x * u.z, d.x * u.y - d.y * u.x);
    }

    /** The listener's position and right, for tests: {x, y, z, rightX, rightY, rightZ}. */
    public float[] listener() {
        return new float[] {ears[0].x, ears[0].y, ears[0].z, ears[0].rightX, ears[0].rightY, ears[0].rightZ};
    }

    /** App suspended: pause every sound and the music. */
    public void suspend() {
        if (suspended) {
            return;
        }
        suspended = true;
        for (Sound sound : used.values()) {
            sound.pause();
        }
        pauseTracks();
    }

    /** App resumed: resume sounds, and the music unless the game paused it. */
    public void resume() {
        if (!suspended) {
            return;
        }
        suspended = false;
        for (Sound sound : used.values()) {
            sound.resume();
        }
        if (!pausedByGame) {
            playTracks();
        }
    }

    /** Before an asset is unloaded: stop it if it is a playing sound or music. */
    public void release(String assetId) {
        if (current != null && current.id.equals(assetId)) {
            current.music.stop();
            current = null;
        }
        if (fadingOut != null && fadingOut.id.equals(assetId)) {
            fadingOut.music.stop();
            fadingOut = null;
        }
        Sound sound = used.remove(assetId);
        if (sound != null) {
            sound.stop();
            instances.remove(assetId);
            removeLoops(assetId);
        }
    }

    /** Shutdown: stop everything. */
    public void stopAll() {
        for (Sound sound : used.values()) {
            sound.stop();
        }
        used.clear();
        instances.clear();
        removeLoops(null);
        finishFadeOut();
        if (current != null) {
            current.music.stop();
            current = null;
        }
    }

    private void pauseTracks() {
        if (current != null) {
            current.music.pause();
        }
        if (fadingOut != null) {
            fadingOut.music.pause();
        }
    }

    private void playTracks() {
        if (current != null) {
            current.music.play();
        }
        if (fadingOut != null) {
            fadingOut.music.play();
        }
    }

    private void applyMusicVolume() {
        float base = volumes[0] * volumes[1];
        if (current != null) {
            current.setVolume(base * current.fade);
        }
        if (fadingOut != null) {
            fadingOut.setVolume(base * Math.max(0f, fadingOut.fade));
        }
    }

    private float clamp(String what, float value, float min, float max) {
        if (value < min || value > max || Float.isNaN(value)) {
            if (clampWarned.add(what)) {
                LOG.debug("Audio " + what + " " + value + " is outside " + min + ".." + max + "; clamped (logged once)");
            }
            return Float.isNaN(value) ? min : MathUtils.clamp(value, min, max);
        }
        return value;
    }
}
