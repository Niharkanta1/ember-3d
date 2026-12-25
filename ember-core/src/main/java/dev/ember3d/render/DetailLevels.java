package dev.ember3d.render;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * Simpler models for an entity that is small on the screen (F3-143), next to a {@code Model}, instanced or not, animated
 * or not (F3-159). What counts is the sphere around the model, as a share of the screen's height. A level changes back a
 * tenth later than it changed, so nothing flickers, and the two models pass into each other within {@link #blend}
 * seconds. {@code gradlew makeDetail} makes the simpler models, with Blender.
 *
 * <pre>{@code
 * DetailLevels d = world.add(unit, new DetailLevels());
 * d.middle = "model.soldier.middle";
 * d.far = "model.soldier.far";
 * }</pre>
 *
 * <p>An animated model moves its simpler ones: their nodes need the names of its own. The shadow of an instanced model
 * is cast by the model one level simpler, that of others by the one that is drawn. With a {@code BakedAnimator} every
 * level's model needs the clips in its manifest entry's {@code "bake"}.
 */
@PublicApi
public final class DetailLevels {

    /** The model asset drawn below {@link #middleBelow}; null leaves this level out. */
    @FieldHelp("the model when it is smaller; empty: none")
    public String middle;
    /** The model asset drawn below {@link #farBelow}; null leaves this level out. */
    @FieldHelp("the model when it is very small; empty: none")
    public String far;
    @FieldHelp(value = "of the screen's height", min = 0f, max = 1f)
    public float middleBelow = 0.2f;
    @FieldHelp(value = "of the screen's height", min = 0f, max = 1f)
    public float farBelow = 0.08f;
    /** Below this nothing is drawn, no shadow either; 0 draws it always. */
    @FieldHelp(value = "of the screen's height; not drawn below it, 0: always drawn", min = 0f, max = 1f)
    public float goneBelow = 0.01f;

    /** Seconds in which one level passes into the next (F3-159), drawn as points of both; 0 changes at once. */
    @FieldHelp(value = "seconds in which one model passes into the other; 0: at once", min = 0f, max = 2f)
    public float blend = 0.2f;

    /** Written by the engine: 0 the {@code Model}'s own, 1 {@link #middle}, 2 {@link #far}, 3 not drawn. */
    public int level;

    /** For the component registry and prefabs. */
    public DetailLevels() {
    }

    public DetailLevels(String middle, String far) {
        this.middle = middle;
        this.far = far;
    }
}
