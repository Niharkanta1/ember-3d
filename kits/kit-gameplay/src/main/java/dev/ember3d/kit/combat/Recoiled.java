package dev.ember3d.kit.combat;

import dev.ember3d.core.PublicApi;

/** A shot of a weapon with {@link Recoil} (F3-129): degrees up and to the right for the shooter's camera. */
@PublicApi
public record Recoiled(int entity, float up, float right) {
}
