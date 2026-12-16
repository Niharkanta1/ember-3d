package dev.ember3d.physics;

import dev.ember3d.core.PublicApi;

/**
 * A {@link PathMover} reached a point of its way (F3-063); queued on the event bus of {@link Physics}.
 *
 * @param entity the mover
 * @param point  0 for its start, then the points in their order from 1; with {@link PathMover#by} the far end is 1
 */
@PublicApi
public record PathMoverArrived(int entity, int point) {
}
