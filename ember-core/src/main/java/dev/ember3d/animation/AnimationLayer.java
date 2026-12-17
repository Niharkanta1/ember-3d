package dev.ember3d.animation;

import dev.ember3d.core.PublicApi;

/**
 * A second clip on a part of the body, over what the entity's {@link Animator} plays (F3-068), a component: shooting
 * with the upper body while the legs run.
 *
 * <pre>{@code
 * AnimationLayer upper = world.add(hero, new AnimationLayer("upper"));
 * upper.play("1H_Ranged_Shoot");      // fades in, plays once, fades out
 * }</pre>
 *
 * <p>{@link #mask} says which bones: a mask of the model's clip file ({@code *.clips.json}) or the name of a bone. An
 * entity has one layer, and it needs an {@link Animator}. Its clock runs with the {@link Animator}'s. From data:
 * {@code "AnimationLayer": { "mask": "upper" }}.
 */
@PublicApi
public final class AnimationLayer {

    /**
     * A mask of the model's clip file, or the name of a bone: that bone and all below it. Null: the whole body. Read
     * every frame, as all fields here but {@link #finished}.
     */
    public String mask;
    /** The clip, or null: the layer fades out. Setting another one plays it from its start. */
    public String clip;
    /** Whether the clip loops; one that does not plays once and then fades out. */
    public boolean loop;
    public float speed = 1f;
    /** Seconds until the layer is there, and to change to another clip. */
    public float fadeIn = 0.1f;
    /** Seconds until it has gone. */
    public float fadeOut = 0.15f;
    /** How much of the whole layer is seen, 0 to 1. */
    public float weight = 1f;
    /** Written by the engine: a clip that does not loop has ended. */
    public boolean finished;

    private int plays;

    /** The whole body, no clip yet; for the component registry and prefabs. */
    public AnimationLayer() {
    }

    public AnimationLayer(String mask) {
        this.mask = mask;
    }

    /** Plays a clip once from its start, also when it is the one playing. */
    public void play(String clip) {
        this.clip = clip;
        loop = false;
        finished = false;
        plays++;
    }

    /** How many times {@link #play} was called (the engine compares it). */
    public int playCount() {
        return plays;
    }
}
