package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;

/** The player reached a locked door without its key (F3-041). */
@PublicApi
public record DoorLocked(SectorLayout layout, int room, int socket, String lock) {
}
