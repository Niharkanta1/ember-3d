package dev.ember3d.kit.vehicle;

import dev.ember3d.core.PublicApi;

/** Sent by {@link RaceSystem} when a car has driven all laps, in so many seconds (F3-139). */
@PublicApi
public record RaceFinished(int car, int place, float time) {
}
