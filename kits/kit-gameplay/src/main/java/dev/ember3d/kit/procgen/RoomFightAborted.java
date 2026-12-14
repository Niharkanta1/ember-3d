package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;

/** A running fight was abandoned (the player died): the room stays uncleared (F3-041). */
@PublicApi
public record RoomFightAborted(SectorLayout layout, int room) {
}
