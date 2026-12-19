package dev.ember3d.animation;

import dev.ember3d.core.PublicApi;

/**
 * Hands the pose of an entity's model to other code instead of its animation (F3-089): a ragdoll writes the bones from
 * physics. Each frame the world pass asks {@link #source} first; when it answers true, the model's clips and
 * {@link Animator} do not pose it in that frame. Without a source, or after it answers false, the model is animated
 * as before. Plain data.
 *
 * <pre>{@code
 * world.add(enemy, new PoseOverride()).source = (entity, bones, delta) -> {
 *     bones.setWorld(bones.find("head"), headPose);
 *     bones.apply();
 *     return true;
 * };
 * }</pre>
 */
@PublicApi
public final class PoseOverride {

    /** What poses the model; null: its animation. */
    public PoseSource source;
}
