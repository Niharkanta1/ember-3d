package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;

/** A new unit comes out of a building (F3-148). */
@PublicApi
public record UnitMade(int unit, String type, int building, int team) {
}
