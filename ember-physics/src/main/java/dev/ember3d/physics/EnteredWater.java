package dev.ember3d.physics;

import dev.ember3d.core.PublicApi;

/**
 * A character or a dynamic body came into {@link Water} (F3-082), for a splash or a sound; queued after the step, once
 * until {@link LeftWater}. Going from one water into another that touches it sends nothing.
 *
 * @param entity what came in; an earlier handler may have destroyed it: check {@code world.isAlive}
 * @param speed  how fast it was, in metres per second
 */
@PublicApi
public record EnteredWater(int entity, float speed) {
}
