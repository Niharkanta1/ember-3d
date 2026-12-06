package dev.ember3d.kit.character;

import dev.ember3d.core.PublicApi;

/** A {@link CharacterMotor} started a dodge along (dirX, dirZ), a unit direction (F3-028). Queued. */
@PublicApi
public record DodgeStarted(int entity, float dirX, float dirZ) {
}
