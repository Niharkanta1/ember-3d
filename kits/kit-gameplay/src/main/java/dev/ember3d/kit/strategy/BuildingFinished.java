package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;

/** A building can be used (F3-148). */
@PublicApi
public record BuildingFinished(int building, String type, int team) {
}
