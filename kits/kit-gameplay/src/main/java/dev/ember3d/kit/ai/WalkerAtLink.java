package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * A {@link Walker} stands at a ladder, a door or a link of the game's own and waits (F3-100). The game moves it to the
 * other end, or opens the door and calls {@link Walker#finishLink}. Jumps and drops it takes by itself.
 *
 * @param linkId the number the level gave the link
 * @param start where it stands
 * @param end where the link leads; both are the event's own
 */
@PublicApi
public record WalkerAtLink(int entity, WayKind kind, int linkId, Vector3 start, Vector3 end) {
}
