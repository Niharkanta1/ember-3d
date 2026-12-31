package dev.ember3d.input;

import dev.ember3d.core.PublicApi;

/** A gamepad took a lost seat back with <em>join</em> (F3-180); queued. */
@PublicApi
public record PlayerDeviceFound(int seat) {
}
