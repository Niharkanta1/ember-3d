package dev.ember3d.kit.stats;

import dev.ember3d.core.PublicApi;

/** An attribute's computed value changed (F3-045); not published for the first value an attribute gets. */
@PublicApi
public record StatChanged(int entity, String attribute, float oldValue, float newValue) {
}
