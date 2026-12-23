package dev.ember3d.kit.combat;

import dev.ember3d.core.PublicApi;

/** Rounds are in the magazine of a weapon; {@code rounds} came in (F3-129). See {@link Ammo}. */
@PublicApi
public record Reloaded(int entity, int rounds) {
}
