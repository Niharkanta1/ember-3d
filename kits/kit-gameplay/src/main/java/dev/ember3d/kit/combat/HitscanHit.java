package dev.ember3d.kit.combat;

import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * Where a ray of a {@link Weapon#hitscan} weapon ended (F3-129), for tracers, marks and sounds: one for each target it
 * hurt, and one for its end at a wall or in the air.
 *
 * @param target what was hit, also a wall; {@link World#NONE} in the air
 * @param damage 0 for what takes none
 * @param part   the name of the {@link HitParts} part, or empty
 */
@PublicApi
public record HitscanHit(int shooter, int target, int damage, String part, float fromX, float fromY, float fromZ,
        float toX, float toY, float toZ, float normalX, float normalY, float normalZ) {
}
