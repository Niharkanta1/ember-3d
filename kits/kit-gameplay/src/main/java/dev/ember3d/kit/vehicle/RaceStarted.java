package dev.ember3d.kit.vehicle;

import dev.ember3d.core.PublicApi;

/** Sent by {@link RaceSystem} when the countdown is over (F3-139). */
@PublicApi
public record RaceStarted(int laps) {
}
