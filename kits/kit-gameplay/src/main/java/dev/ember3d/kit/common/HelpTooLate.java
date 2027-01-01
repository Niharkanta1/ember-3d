package dev.ember3d.kit.common;

import dev.ember3d.core.PublicApi;

/** Nobody can help this one up any more (F3-182); {@link DownedSystem#standUp} still can. */
@PublicApi
public record HelpTooLate(int entity) {
}
