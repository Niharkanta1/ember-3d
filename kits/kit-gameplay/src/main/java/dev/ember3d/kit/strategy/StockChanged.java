package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;

/** A team has more or less of something than before (F3-148). */
@PublicApi
public record StockChanged(int team, String kind, int amount) {
}
