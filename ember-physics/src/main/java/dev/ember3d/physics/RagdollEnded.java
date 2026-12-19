package dev.ember3d.physics;

import dev.ember3d.core.PublicApi;

/**
 * A ragdoll ended (F3-089): its parts are gone.
 *
 * @param frozen true: the model stays in its last pose and the entity is the game's to keep or destroy; false: the
 *     entity was destroyed ({@link Ragdoll#freezeWhenAsleep} off), or the ragdoll could not be made and the model is as
 *     before, for the game's death animation
 */
@PublicApi
public record RagdollEnded(int entity, boolean frozen) {
}
