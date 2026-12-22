package dev.ember3d.audio;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * A looping sound on an entity (F3-032): {@link SoundEmitterSystem} keeps a loop of {@link #sound} playing at the
 * entity's world position while {@link #playing}, and stops it when {@code playing} turns false or the entity goes
 * away. Use mono sounds: stereo sounds are not panned.
 */
@PublicApi
public final class SoundEmitter {

    /** A sound asset ID (manifest type {@code sound}). */
    public String sound;
    /** 0..1, times the master and sfx volumes and the distance gain; applies when the loop starts. */
    @FieldHelp(min = 0f, max = 1f)
    public float volume = 1f;
    /** 0.5..2 (1 = normal); applies when the loop starts. */
    @FieldHelp(min = 0.5f, max = 2f)
    public float pitch = 1f;
    /** Loops while true. */
    public boolean playing = true;

    /** The running loop, or -1. */
    long instance = -1;
    /** The sound the loop was started with. */
    String started;
}
