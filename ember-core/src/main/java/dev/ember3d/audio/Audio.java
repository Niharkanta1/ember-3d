package dev.ember3d.audio;

import com.badlogic.gdx.graphics.Camera;
import dev.ember3d.core.PublicApi;

/**
 * Sound effects and music by asset ID (F-011), available as {@code context.audio()}. Sounds are manifest entries of
 * type {@code sound}, music of type {@code music}. Volumes combine master × category × the call's volume. Music fades
 * and crossfades run on real time, so they finish while the game is paused; pausing the game does not touch audio.
 * Everything pauses while the app is suspended. Render thread only.
 */
@PublicApi
public interface Audio {

    /** Plays a sound at full volume, normal pitch, centred. Returns the instance ID, or -1 if nothing played. */
    long play(String soundId);

    /**
     * Plays a sound.
     *
     * @param volume 0..1, times the master and sfx volumes
     * @param pitch  0.5..2 (1 = normal)
     * @param pan    -1 (left) .. 1 (right)
     * @return the instance ID, or -1 if nothing played
     */
    long play(String soundId, float volume, float pitch, float pan);

    /** Plays a sound with a random pitch and volume within ±{@code variation} (0..1), for repeated sounds. */
    long playVaried(String soundId, float variation);

    /**
     * Plays a sound at a world position (F3-032): full volume within the sound's near distance of the listener, falling
     * linearly to silence at its far distance, panned by the side of the listener it is on. Not played beyond far.
     * Pan works on mono sounds only; stereo sounds play centred.
     *
     * @return the instance ID, or -1 if nothing played
     */
    long playAt(String soundId, float x, float y, float z);

    /** {@link #playAt(String, float, float, float)} with a volume (0..1) and pitch (0.5..2). */
    long playAt(String soundId, float x, float y, float z, float volume, float pitch);

    /**
     * Starts a looping sound at a world position. Its gain and pan follow the listener and
     * {@link #setSoundPosition} every frame; beyond its far distance it is silent but keeps running. It plays until
     * {@link #stop(long)}. Loops ignore {@link #setLimit}.
     *
     * @return the instance ID, or -1 if nothing played
     */
    long loopAt(String soundId, float x, float y, float z, float volume, float pitch);

    /** Moves a loop started with {@link #loopAt}; ignored for other or stopped instances. */
    void setSoundPosition(long instance, float x, float y, float z);

    /**
     * Changes how loud (0..1) and how high (0.5..2) a loop started with {@link #loopAt} plays, for an engine or the wind;
     * ignored for other or stopped instances.
     */
    void setLoop(long instance, float volume, float pitch);

    /** Stops one instance, a loop or a one-shot; ignored for -1 and unknown instances. */
    void stop(long instance);

    /** True while a loop started with {@link #loopAt} is running. */
    boolean isLooping(long instance);

    /**
     * Ties a loop to its owner's updates: it stops by itself at the first frame in which {@link #setSoundPosition}
     * was not called for it. For loops on entities, which may be destroyed or cleared with their scene.
     */
    void tether(long instance);

    /** Full volume within {@code near} metres of the listener, silent beyond {@code far}; for every sound without its
     *  own distances. Defaults: 4 and 30. */
    void setDefaultDistances(float near, float far);

    /** The distances of one sound, overriding the default. Requires 0 <= near < far. */
    void setDistances(String soundId, float near, float far);

    /**
     * Hears from this point, with this right direction (any length), instead of the camera, until
     * {@link #listenFromCamera()}.
     */
    void setListener(float x, float y, float z, float rightX, float rightY, float rightZ);

    /**
     * The listener follows the renderer's camera (the default): the point on the ground (y = 0) the camera looks at
     * when it looks down, otherwise the camera's position; its right is the camera's right.
     */
    void listenFromCamera();

    /**
     * Hears from several cameras, for the parts of a split screen (F3-181), until {@link #listenFromCamera()} or
     * {@link #setListener}: each like the renderer's, and a sound as the nearest one hears it.
     *
     * @param cameras 1 to 4; asked again in every frame
     */
    void listenFrom(Camera... cameras);

    /** Stops every playing instance of a sound. */
    void stop(String soundId);

    /** At most this many instances of the sound at once; a new one stops the oldest. 0 = no limit. */
    void setLimit(String soundId, int maxInstances);

    /** Plays looping music, crossfading from the current track over {@code fadeSeconds} (0 = switch at once). */
    void playMusic(String musicId, float fadeSeconds);

    void playMusic(String musicId, float fadeSeconds, boolean loop);

    /** Fades the current music out over {@code fadeSeconds} (0 = at once) and stops it. */
    void stopMusic(float fadeSeconds);

    /** Pauses the music (the game's choice, for example in a pause menu); fades wait too. */
    void pauseMusic();

    void resumeMusic();

    /** The music asset ID playing or fading in, or null. */
    String currentMusic();

    /** Sets a category volume, 0..1; playing music follows at once. */
    void setVolume(AudioCategory category, float volume);

    float volume(AudioCategory category);
}
