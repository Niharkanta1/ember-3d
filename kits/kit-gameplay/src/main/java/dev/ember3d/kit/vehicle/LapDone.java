package dev.ember3d.kit.vehicle;

import dev.ember3d.core.PublicApi;

/** Sent by {@link RaceSystem} when a car has driven a whole lap, in so many seconds (F3-139). */
@PublicApi
public record LapDone(int car, int lap, float time) {
}
