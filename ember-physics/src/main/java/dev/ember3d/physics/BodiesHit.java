package dev.ember3d.physics;

import dev.ember3d.core.PublicApi;

/**
 * Two bodies struck each other (F3-061); queued for bodies with {@link RigidBody#hitSpeed}, at most once per pair and
 * step. An earlier handler may have destroyed one of them: check {@code world.isAlive}.
 *
 * @param a       the body that asked for it; if both did, the one with the smaller entity number
 * @param b       the other body
 * @param x       where they touched, with {@code y} and {@code z}
 * @param normalX the direction from b to a, length 1, with {@code normalY} and {@code normalZ}
 * @param speed   how fast they came together along the normal, in metres per second
 */
@PublicApi
public record BodiesHit(int a, int b, float x, float y, float z, float normalX, float normalY, float normalZ,
        float speed) {
}
