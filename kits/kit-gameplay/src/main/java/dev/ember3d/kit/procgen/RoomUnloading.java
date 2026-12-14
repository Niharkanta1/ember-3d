package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;

/**
 * A streamed room is about to be destroyed (F3-039); published before its entities go, so handlers can read their
 * state. Do not keep or change the array, and do not destroy the entities yourself.
 */
@PublicApi
public record RoomUnloading(SectorLayout layout, int room, IntArray entities) {
}
