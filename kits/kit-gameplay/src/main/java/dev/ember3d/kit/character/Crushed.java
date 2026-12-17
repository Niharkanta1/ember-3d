package dev.ember3d.kit.character;

import dev.ember3d.core.PublicApi;

/**
 * The platform {@code by} presses a {@link CharacterController} against something and it cannot get away (F3-064).
 * Queued, once each time; nothing else happens, so the game decides.
 */
@PublicApi
public record Crushed(int entity, int by) {
}
