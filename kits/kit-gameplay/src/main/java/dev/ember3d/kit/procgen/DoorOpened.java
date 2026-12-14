package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;

/** The player opened the door at that socket (F3-041). */
@PublicApi
public record DoorOpened(SectorLayout layout, int room, int socket) {
}
