package dev.ember3d.render;

import dev.ember3d.core.PublicApi;

/**
 * How bright the picture is taken (F3-153), from {@code renderer.exposure()}; an environment file's {@code "exposure"}
 * is used in its place. On {@link QualityTier#SEMIREALISTIC} lamps, sky and sun may be many times brighter than white,
 * and this decides what of them the screen shows. On {@code LOW_POLY} only {@link #stops} does something,
 * unless the game asks for {@link RenderFeature#TONE_MAPPING} and the parts beside it (F3-167).
 */
@PublicApi
public final class Exposure {

    /** Added to the exposure: +1 is twice as bright, -1 half. */
    public float stops;
    /** Follows the picture's mean brightness, as an eye gets used to light and dark; {@link #stops} is added to it. */
    public boolean automatic;
    /** The least and the most that {@link #automatic} may choose, in stops. A small most keeps a night dark. */
    public float min = -4f;
    /** See {@link #min}. */
    public float max = 4f;
    /** How fast it gets used to more light, in stops a second. */
    public float toBright = 3f;
    /** How fast it gets used to the dark, in stops a second. */
    public float toDark = 1f;
    /** The curve at the end. */
    public ToneMap toneMap = ToneMap.NEUTRAL;
    /** A texture asset with a table of colours, 1024 x 32: 32 squares for blue, in each red to the right and green
     * down. Null for none. */
    public String table;

    /** Made by the renderer; games get theirs from {@code renderer.exposure()}. */
    public Exposure() {
    }

    /** Back to the standard values. */
    public Exposure reset() {
        stops = 0f;
        automatic = false;
        min = -4f;
        max = 4f;
        toBright = 3f;
        toDark = 1f;
        toneMap = ToneMap.NEUTRAL;
        table = null;
        return this;
    }
}
