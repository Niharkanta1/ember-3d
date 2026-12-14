package dev.ember3d.kit.interaction;

import dev.ember3d.core.PublicApi;

/** An interactor used its focused interactable (F3-047); what happens is the game's. */
@PublicApi
public record Interacted(int actor, int target) {
}
