package dev.ember3d.kit.interaction;

import dev.ember3d.core.PublicApi;

/** An interactor's focus changed (F3-047); {@code target} is {@code World.NONE} when nothing is in reach. */
@PublicApi
public record InteractionFocus(int actor, int target) {
}
