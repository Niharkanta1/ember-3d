package dev.ember3d.particles;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.core.PublicApi;

/**
 * How a trail or a beam looks, made in code (F3-121) and named with {@link Particles#defineTrail}. A file,
 * {@code *.trail.json}, can do more: curves, several colours.
 */
@PublicApi
public final class TrailStyle {

    /** How long a point of a trail stays. Beams do not use it. */
    public float seconds = 0.4f;
    /** Metres between two points. */
    public float pointEvery = 0.1f;
    /** In metres, at the front of a trail or the start of a beam, and at its end. */
    public float startWidth = 0.1f;
    public float endWidth;
    public final Color startColor = new Color(Color.WHITE);
    public final Color endColor = new Color(1f, 1f, 1f, 0f);
    /** Added to the picture, as light is; false is alpha blended, as smoke is. */
    public boolean additive = true;
    /** A texture whose left side is the front; null is plain with soft sides. */
    public String texture;
    /** The texture's length in metres; 0 stretches one over the whole trail. */
    public float repeat;
    /** Lies on the ground instead of facing the camera. */
    public boolean flat;
    /** Beams: how far they stray to the sides, as a share of their length; 0 is straight. */
    public float jagged;
    /** Beams: how many smaller ones leave it. */
    public int branches;
    /** Beams: new shapes in a second. */
    public float shapes = 15f;

    public TrailStyle setWidth(float start, float end) {
        startWidth = start;
        endWidth = end;
        return this;
    }

    public TrailStyle setColors(Color start, Color end) {
        startColor.set(start);
        endColor.set(end);
        return this;
    }
}
