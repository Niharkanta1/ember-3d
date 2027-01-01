package dev.ember3d.input;

import dev.ember3d.core.PublicApi;

/** A person took a seat with <em>join</em> (F3-180); queued. */
@PublicApi
public record PlayerJoined(int seat) {
}
