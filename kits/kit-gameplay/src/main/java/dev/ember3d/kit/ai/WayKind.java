package dev.ember3d.kit.ai;

import dev.ember3d.core.PublicApi;

/** How a walker gets to a point of its {@link Way} (F3-100). */
@PublicApi
public enum WayKind {
    WALK, JUMP, DROP, LADDER, DOOR, CUSTOM
}
