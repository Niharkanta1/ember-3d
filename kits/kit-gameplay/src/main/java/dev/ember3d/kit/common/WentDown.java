package dev.ember3d.kit.common;

import dev.ember3d.core.PublicApi;

/** Somebody with {@link Downed} lies down (F3-182), right after their {@link Died}. */
@PublicApi
public record WentDown(int entity) {
}
