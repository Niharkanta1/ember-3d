package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;

/**
 * One tree planned by the {@link CoverPlanner} (F3-080). Positions are world metres on whole millimetres; yaw 0 faces
 * +Z.
 *
 * @param kind the tree kind's index in its {@link CoverRules}
 * @param y the model's height: the lowest ground under the trunk, so no root floats
 * @param trunkY the trunk entity's height: as {@link Scattered#y()}, the ground under its footprint plus its lift
 * @param scale the model's scale
 * @param radius the trunk's footprint radius in metres; 0 for a tree without a trunk (a bush)
 * @param index the tree's number in its area, the same on every device
 */
@PublicApi
public record CoverTree(int kind, String model, String material, String trunk, float x, float y, float trunkY, float z,
        float yawDegrees, float scale, float radius, int index) {

    /** The trunk as the scatter checks see it: a prop that blocks the way (F3-079). */
    Scattered asObstacle() {
        return new Scattered(trunk, null, x, trunkY, z, yawDegrees, radius, ScatterEntry.Layer.PROP, index);
    }
}
