package dev.ember3d.particles;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * Plays an effect on an entity (F3-120): it follows the entity's place and turn, and ends with it. Needs an
 * {@link EffectSourceSystem} in the scene. An effect that ends by itself is played once; set {@link #playing} to false
 * and to true again for another time.
 */
@PublicApi
public final class EffectSource {

    /** The ID of an effect file, such as {@code "effect.campfire"}. */
    public String effect;
    /** False lets it run out: no new particles, and those that are there live to their end. */
    public boolean playing = true;
    /** 1 is the file's own speed. */
    @FieldHelp(value = "1 is the effect's own speed", min = 0f)
    public float speed = 1f;
    /** 1 is the file's own size. */
    @FieldHelp(value = "1 is the effect's own size", min = 0f)
    public float scale = 1f;
    /** From the entity's position, in metres; it turns with the entity. */
    public final Vector3 offset = new Vector3();

    /** What {@link Particles#play} gave; 0 before that. */
    int handle;
    /** The effect that {@link #handle} is of. */
    String started;
}
