package dev.ember3d.animation;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * Plays one clip on a {@code Model} that is drawn together with hundreds of others (F3-143): {@code Model.instanced}
 * must be on, and the model's manifest entry must name the clips:
 *
 * <pre>{@code
 * { "id": "model.soldier", "path": "models/soldier.glb", "type": "model", "bake": ["Idle", "Walking_A"] }
 * }</pre>
 * <pre>{@code
 * world.add(unit, new BakedAnimator("Idle")).time = random.nextFloat();   // not all in step
 * world.get(unit, BakedAnimator.class).play("Walking_A", true);
 * }</pre>
 *
 * <p>One clip changes to the next at once. For blending, layers, things on bones or a {@code PoseOverride} use an
 * {@code Animator} instead; such a model is drawn by itself. Clips advance as those of an {@code Animator} do: with the
 * game's time, and only while the model is visible.
 */
@PublicApi
public final class BakedAnimator {

    /** One of the model's baked clips; null shows the rest pose. */
    public String clip;
    /** Seconds into the clip; the engine moves it on, and it may be set. */
    @FieldHelp(value = "into the clip", unit = "s", min = 0f)
    public float time;
    /** Negative plays backwards, 0 holds. */
    public float speed = 1f;
    /** Off: it plays once and holds its last pose. */
    public boolean loop = true;
    /** Written by the engine: a clip that does not loop has ended. */
    public boolean finished;

    /** For the component registry and prefabs. */
    public BakedAnimator() {
    }

    /** Plays {@code clip}, looping. */
    public BakedAnimator(String clip) {
        this.clip = clip;
    }

    /** Plays a clip from its start. */
    public void play(String clip, boolean loop) {
        this.clip = clip;
        this.loop = loop;
        time = 0f;
        finished = false;
    }
}
