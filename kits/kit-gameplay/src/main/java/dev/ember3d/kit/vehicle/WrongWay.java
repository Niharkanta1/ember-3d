package dev.ember3d.kit.vehicle;

import dev.ember3d.core.PublicApi;

/** Sent by {@link RaceSystem} when a car goes against the track's way, and when it does no more (F3-139). */
@PublicApi
public record WrongWay(int car, boolean wrong) {
}
