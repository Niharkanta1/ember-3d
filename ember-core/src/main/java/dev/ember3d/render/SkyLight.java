package dev.ember3d.render;

import dev.ember3d.core.PublicApi;

/**
 * The light and the reflections that come from the sky (F3-154), from {@code renderer.skyLight()}. On {@link
 * QualityTier#SEMIREALISTIC} they take the place of an environment's two ambient colours wherever its file has a sky,
 * except inside a {@link ReflectionProbe} and in an {@link EnvironmentArea} whose file has {@code "ambient"} and no
 * sky, such as a cave. Cartoon shaders keep the ambient colours, and so does {@code LOW_POLY},
 * unless the game asks for {@link RenderFeature#SKY_LIGHT}, which has no reflection probes.
 */
@PublicApi
public final class SkyLight {

    /** Times the sky's light and its reflections, 0 or more. The drawn sky stays as it is. */
    public float intensity = 1f;
    /** Times the reflections of the sky and the probes alone, 0 or more; 1 is true to life. */
    public float reflections = 1f;
    int refreshes;

    /** Made by the renderer; games get theirs from {@code renderer.skyLight()}. */
    public SkyLight() {
    }

    /**
     * Takes the pictures of all probes without a file again in the next frame, for instance after a lamp was switched
     * off. That takes up to 30 ms a probe, so do it where nobody sees a pause. The sky follows by itself.
     */
    public void refresh() {
        refreshes++;
    }
}
