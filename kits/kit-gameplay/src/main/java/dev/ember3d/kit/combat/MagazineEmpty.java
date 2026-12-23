package dev.ember3d.kit.combat;

import dev.ember3d.core.PublicApi;

/** The trigger was pulled on an empty magazine (F3-129): once until it is let go. See {@link Ammo}. */
@PublicApi
public record MagazineEmpty(int entity) {
}
