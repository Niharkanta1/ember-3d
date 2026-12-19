package dev.ember3d.physics;

import dev.ember3d.core.PublicApi;

/** A character or a dynamic body is out of all {@link Water} again, or the water is gone (F3-082). */
@PublicApi
public record LeftWater(int entity) {
}
