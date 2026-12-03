package dev.ember3d.kit.common;

import dev.ember3d.core.PublicApi;

/** An entity that passes a zone's filters left it (F-021). */
@PublicApi
public record ZoneExited(int zone, int entity, String name) {
}
