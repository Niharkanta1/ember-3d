package dev.ember3d.nav;

import dev.ember3d.core.PublicApi;

/** What happens at a corner of a {@link NavMeshPath}: walk on, or take an off-mesh link of a {@link NavLinkKind}. */
@PublicApi
public enum NavCornerKind {
    WALK, JUMP, DROP, LADDER, DOOR, CUSTOM
}
