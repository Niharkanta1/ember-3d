package dev.ember3d.physics;

import dev.ember3d.core.PublicApi;

/**
 * Makes a level node, a map object or any entity a stop on the way of a {@link PathMover} with the same
 * {@link PathMover#path}, in the same level (F3-063). Read when the mover is made. Plain data.
 */
@PublicApi
public final class PathPoint {

    /** The name of the path. */
    public String path;
    /** Where in the path: smaller numbers come first. */
    public int order;
    /** Seconds to wait here; below 0: the mover's own {@link PathMover#wait}. */
    public float wait = -1f;
}
