package dev.ember3d.animation;

import dev.ember3d.core.PublicApi;

/**
 * Plays the animation clips of the entity's skinned {@code Model} (F3-026), a component. Set {@link #clip} to a clip
 * name of the model's glTF file (Blender's action names); changing it cross-fades from the current pose over
 * {@link #fade} seconds. Clips advance with the game's scaled frame time ({@code Time.delta()}), so they stop while
 * the game is paused, and only while the model is drawn (a hidden model keeps its pose). Skinned models may have at
 * most 48 joints.
 *
 * <pre>{@code
 * Animator anim = world.add(enemy, new Animator("Running_A"));
 * anim.clip = "Death_A";     // later: blends into the death clip
 * anim.loop = false;          // plays once, then AnimationFinished is queued
 * }</pre>
 *
 * <p>The fields {@link #playing}, {@link #time}, {@link #duration} and {@link #finished} are written by the engine every
 * frame. An unknown clip is logged once and nothing plays. Registered with the component registry:
 * {@code "Animator": { "clip": "Idle" }}.
 */
@PublicApi
public final class Animator {

    /** The clip to play, or null to hold the current pose. Read every frame. */
    public String clip;
    /** Whether the clip loops (default true); one that does not plays once and holds its last frame. */
    public boolean loop = true;
    /** Playback speed (default 1; negative plays backwards; 0 holds). Read every frame. */
    public float speed = 1f;
    /** Seconds to cross-fade when {@link #clip} changes (default 0.2; 0 cuts). */
    public float fade = 0.2f;
    /** Holds the clip where it is. Read every frame. */
    public boolean paused;

    /** Written by the engine: the clip being played, or null. */
    public String playing;
    /** Written by the engine: seconds into {@link #playing}. */
    public float time;
    /** Written by the engine: the length of {@link #playing} in seconds. */
    public float duration;
    /** Written by the engine: a clip that does not loop has ended (reset when a clip starts). */
    public boolean finished;

    private int restarts;

    /** No clip yet; for the component registry and prefabs. */
    public Animator() {
    }

    /** Plays {@code clip}, looping. */
    public Animator(String clip) {
        this.clip = clip;
    }

    /** Plays the current clip again from its start, with the fade (an attack hit twice). */
    public void restart() {
        restarts++;
    }

    /** How many times {@link #restart()} was called (the engine compares it). */
    public int restartCount() {
        return restarts;
    }
}
