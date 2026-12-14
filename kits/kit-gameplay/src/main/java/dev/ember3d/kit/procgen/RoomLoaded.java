package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;

/**
 * A streamed room and its socket pieces were built (F3-039); published at once. {@code entities} are the room's own
 * (not the shared door and exit pieces), alive during the handler; do not keep or change the array.
 */
@PublicApi
public record RoomLoaded(SectorLayout layout, int room, IntArray entities) {
}
