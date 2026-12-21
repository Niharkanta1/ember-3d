package dev.ember3d.nav;

import dev.ember3d.core.PublicApi;

/** How an agent takes an off-mesh link ({@link NavInput#addLink}). */
@PublicApi
public enum NavLinkKind {
    JUMP, DROP, LADDER, DOOR, CUSTOM
}
