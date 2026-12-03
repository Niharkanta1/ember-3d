package dev.ember3d.kit.common;

import dev.ember3d.core.PublicApi;

/**
 * An entity that passes a zone's filters entered it (Ember2D F-021); name is the zone entity's name. Phase 2's trigger
 * zones publish it; until then a game may publish it from its own trigger code (F3-008).
 */
@PublicApi
public record ZoneEntered(int zone, int entity, String name) {
}
