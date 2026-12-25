package dev.ember3d.render;

import dev.ember3d.core.PublicApi;

/**
 * Darker corners, folds and gaps (F3-157), from {@code renderer.occlusion()}; an environment file's
 * {@code "occlusion"} is used in its place. It takes away only light from all around, never that of the sun or a lamp.
 * A material can leave it out ({@link Material#setOcclusion}). On {@link QualityTier#LOW_POLY} it does nothing.
 */
@PublicApi
public final class Occlusion {

    /** Whether there is any; the graphics level can turn it off too ({@link GraphicsSettings#occlusion}). */
    public boolean enabled = true;
    /** How many metres away a thing still makes a corner darker, 0.01 to 10. */
    public float radius = 0.6f;
    /** How much of the darkening there is, 0 to 1. */
    public float strength = 1f;

    /** Made by the renderer; games get theirs from {@code renderer.occlusion()}. */
    public Occlusion() {
    }

    /** Back to the standard values. */
    public Occlusion reset() {
        enabled = true;
        radius = 0.6f;
        strength = 1f;
        return this;
    }
}
