package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;

/** The player took the sector's key with that tag (F3-041). */
@PublicApi
public record KeyTaken(SectorLayout layout, String tag) {
}
