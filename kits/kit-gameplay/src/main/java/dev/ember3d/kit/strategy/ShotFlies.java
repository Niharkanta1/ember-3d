package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;

/** An arrow or a stone leaves a unit (F3-147), for the game to draw; it hits after {@code seconds}, whatever comes. */
@PublicApi
public record ShotFlies(int unit, int target, String weapon, float seconds) {
}
