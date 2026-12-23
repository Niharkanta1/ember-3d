package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;

/** A unit begins a strike or a shot (F3-147), for sounds. The blow lands later. */
@PublicApi
public record UnitStrikes(int unit, int target) {
}
