package dev.ember3d.input;

import dev.ember3d.core.PublicApi;

/** A gamepad became the current pad (F-005, I-530); queued at the start of the frame. */
@PublicApi
public record GamepadConnected(String name) {
}
