package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;

/** The player entered a room (at least the inset inside it) (F3-041). */
@PublicApi
public record RoomEntered(SectorLayout layout, int room) {
}
