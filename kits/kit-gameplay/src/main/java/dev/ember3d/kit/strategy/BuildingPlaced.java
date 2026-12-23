package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;

/** A building site is there (F3-148). */
@PublicApi
public record BuildingPlaced(int building, String type, int team) {
}
