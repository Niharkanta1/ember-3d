package dev.ember3d.kit.physics;

import dev.ember3d.core.PublicApi;

/**
 * An explosion went off (F3-088), published right after it pushed and damaged what it reached.
 *
 * @param owner who set it off, or {@code World.NONE}
 * @param bodiesPushed the bodies and characters it pushed
 */
@PublicApi
public record Exploded(float x, float y, float z, float radius, int owner, int bodiesPushed) {
}
