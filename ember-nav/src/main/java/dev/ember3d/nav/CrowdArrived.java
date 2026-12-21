package dev.ember3d.nav;

import dev.ember3d.core.PublicApi;

/** An agent came within its arrival distance of its target and stops (F3-097). */
@PublicApi
public record CrowdArrived(int entity) {
}
