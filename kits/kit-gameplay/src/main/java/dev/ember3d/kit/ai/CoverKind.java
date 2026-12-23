package dev.ember3d.kit.ai;

import dev.ember3d.core.PublicApi;

/** How a cover hides (F3-130). */
@PublicApi
public enum CoverKind {
    /** Hides one who crouches; standing up one shoots over it. */
    LOW,
    /** Hides one who stands; one shoots past its side. */
    HIGH
}
