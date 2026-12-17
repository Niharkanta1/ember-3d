package dev.ember3d.kit.character;

import dev.ember3d.core.PublicApi;

/** A {@link CharacterController} came to the ground at so many metres per second (F3-064). Queued. */
@PublicApi
public record Landed(int entity, float speed) {
}
