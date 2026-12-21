package dev.ember3d.nav;

import dev.ember3d.core.PublicApi;

/**
 * An agent's target cannot be reached (F3-097): it goes to the nearest point it can reach and stops there. Told once,
 * until a target can be reached again.
 */
@PublicApi
public record CrowdNoWay(int entity) {
}
