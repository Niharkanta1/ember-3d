package dev.ember3d.kit.common;

import dev.ember3d.core.PublicApi;

/**
 * An hour began on the {@link WorldClock} while it ran (F3-136); setting the clock does not send it.
 *
 * @param day from 1
 * @param hour 0 to 23
 */
@PublicApi
public record HourBegan(int day, int hour) {
}
