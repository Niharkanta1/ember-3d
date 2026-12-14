package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;

/** A room was cleared: its fight was won, or it had none (F3-041). */
@PublicApi
public record RoomCleared(SectorLayout layout, int room) {
}
