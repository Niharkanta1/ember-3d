package dev.ember3d.kit.combat;

import dev.ember3d.core.PublicApi;

/** A weapon began to put rounds in; {@code seconds} until they are (F3-129). See {@link Ammo}. */
@PublicApi
public record Reloading(int entity, float seconds) {
}
