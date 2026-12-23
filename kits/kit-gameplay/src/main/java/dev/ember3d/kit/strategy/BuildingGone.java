package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;

/** A building or a site was destroyed or given up (F3-148); the entity is no longer there. */
@PublicApi
public record BuildingGone(String type, int team, float x, float z, boolean finished) {
}
