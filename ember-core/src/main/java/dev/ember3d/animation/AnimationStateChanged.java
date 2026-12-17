package dev.ember3d.animation;

import dev.ember3d.core.PublicApi;

/** An entity's {@link AnimationStates} went to another state (F3-069); {@code from} is null for its first one. */
@PublicApi
public record AnimationStateChanged(int entity, String from, String to) {
}
