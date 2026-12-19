package dev.ember3d.navgrid;

import dev.ember3d.core.PublicApi;

/** How an agent gets from a cell of a {@link NavGrid} with heights to a neighbour (F3-086). */
@PublicApi
public enum LinkKind {
    /** Not at all. */
    NONE,
    /** On foot: level, a step or a slope. */
    WALK,
    /** Down over an edge, which is one way unless it can also be jumped up. */
    DROP,
    /** Up onto an edge. */
    JUMP
}
