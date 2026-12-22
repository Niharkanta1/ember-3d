package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;

/**
 * What effects bring into the scene beside their quads (F3-120): lights and copies of models, as they were after the
 * last {@link BillboardSource#update}. {@code ember.particles} implements it.
 */
public interface EffectSink {

    /** The graphics level's limits (F3-083): particles of all effects, the share of each that is made, and rays. */
    void limits(int limit, float share, int rays);

    int lights();

    /** Fills in a light's place and colour, and returns its strength. */
    float light(int i, Vector3 position, Color color);

    float lightRange(int i);

    int copies();

    String copyModel(int i);

    /** The material, or null for the model's own. */
    String copyMaterial(int i);

    void copyAt(int i, Matrix4 out);
}
