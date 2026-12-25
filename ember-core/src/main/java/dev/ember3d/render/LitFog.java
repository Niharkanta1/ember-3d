package dev.ember3d.render;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.core.PublicApi;

/**
 * Fog that sun, moon and lamps shine into (F3-166), from {@code renderer.litFog()}; an environment file's
 * {@code "litFog"} is used in its place. Lamps get a glow around them, and light that falls between columns shows as
 * rays. It lies over everything, glass and particles included. A {@link FogVolume} is thicker fog in one place. On
 * {@link QualityTier#LOW_POLY} it is there for games that ask for {@link RenderFeature#LIT_FOG}, without fog volumes;
 * fog by distance and low fog go on beside it.
 */
@PublicApi
public final class LitFog {

    /** Whether there is any outside of {@link FogVolume}s; an environment file with {@code "litFog"} turns it on. */
    public boolean enabled;
    /** How much it hides, for each metre: 0.05 leaves a third of what is 20 m away. */
    public float thickness = 0.05f;
    /** Metres above 0 where it has thinned to a third. Below 0 it is as thick as at 0. */
    public float height = 3f;
    /** Metres above which there is none, so that a camera high up does not look through it. */
    public float top = 100f;
    /** How uneven it is, 0 to 1: slow clouds in it, which move with the wind. */
    public float uneven = 0.5f;
    /** How much it shines towards a light, 0 to 0.9: at 0 as much to all sides. */
    public float forward = 0.7f;
    /** Metres from the camera to which it is worked out; what is farther away has the fog up to there. */
    public float distance = 100f;
    /** What it does to the light's colour, as it looks on the screen. */
    public final Color color = new Color(Color.WHITE);

    /** Made by the renderer; games get theirs from {@code renderer.litFog()}. */
    public LitFog() {
    }

    /** Back to the standard values. */
    public LitFog reset() {
        enabled = false;
        thickness = 0.05f;
        height = 3f;
        top = 100f;
        uneven = 0.5f;
        forward = 0.7f;
        distance = 100f;
        color.set(Color.WHITE);
        return this;
    }
}
