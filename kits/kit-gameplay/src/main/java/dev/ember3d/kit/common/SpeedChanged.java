package dev.ember3d.kit.common;

import dev.ember3d.core.PublicApi;

/**
 * The game goes at another speed (F3-149).
 *
 * @param speed 0 for paused, to 3
 * @param tooSlow whether the device could not hold the speed before, so that nobody asked for this one
 */
@PublicApi
public record SpeedChanged(int speed, boolean tooSlow) {
}
