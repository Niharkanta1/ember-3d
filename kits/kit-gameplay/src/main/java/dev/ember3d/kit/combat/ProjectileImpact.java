package dev.ember3d.kit.combat;

import dev.ember3d.core.PublicApi;

/**
 * A projectile hit something (F3-029): a hurt entity or a wall ({@code target}), at (x, y, z), where (normalX,
 * normalY, normalZ) points out of the surface (for a hurt entity, back along the flight). Queued; for
 * particles and sound.
 */
@PublicApi
public record ProjectileImpact(int projectile, int target, float x, float y, float z, float normalX, float normalY,
        float normalZ) {
}
