package dev.ember3d.animation;

import dev.ember3d.core.PublicApi;

/** Poses a model in place of its animation (F3-089); see {@link PoseOverride}. Called on the render thread. */
@PublicApi
@FunctionalInterface
public interface PoseSource {

    /**
     * Poses the entity's model for this frame through {@code bones}, or keeps the pose it has.
     *
     * @param delta the frame's scaled time, seconds
     * @return true if it posed the model or keeps its pose; false to let the animation pose it in this frame
     */
    boolean pose(int entity, Bones bones, float delta);
}
