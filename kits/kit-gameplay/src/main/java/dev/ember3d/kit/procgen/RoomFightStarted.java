package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;

/** The player entered an uncleared room with a fight: its doors closed (F3-041). */
@PublicApi
public record RoomFightStarted(SectorLayout layout, int room) {
}
