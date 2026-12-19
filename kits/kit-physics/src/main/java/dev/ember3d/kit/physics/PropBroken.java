package dev.ember3d.kit.physics;

import dev.ember3d.core.PublicApi;

/**
 * A prop broke (F3-087); published when its pieces are made, while the prop is still alive, before it is destroyed.
 *
 * @param entity the prop
 * @param name   the prop's entity name (usually its prefab)
 * @param x      where it was, with {@code y} and {@code z}, in metres
 * @param pieces how many pieces were made
 */
@PublicApi
public record PropBroken(int entity, String name, float x, float y, float z, int pieces) {
}
