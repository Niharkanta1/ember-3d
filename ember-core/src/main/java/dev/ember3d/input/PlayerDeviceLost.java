package dev.ember3d.input;

import dev.ember3d.core.PublicApi;

/** A seat's gamepad was unplugged or ran out (F3-180); the seat stays theirs. Queued. */
@PublicApi
public record PlayerDeviceLost(int seat) {
}
