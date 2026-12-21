package dev.ember3d.nav;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * An agent stands at an off-mesh link it is to take (F3-097). With {@link CrowdSystem#handleLinks} off the game moves
 * it and calls {@link NavCrowd#finishLink}.
 *
 * @param userId the number given to {@link NavInput#addLink}
 * @param start where it takes the link
 * @param end where the link leads; both are the event's own
 */
@PublicApi
public record CrowdLinkReached(int entity, NavLinkKind kind, int userId, Vector3 start, Vector3 end) {
}
