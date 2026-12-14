package dev.ember3d.kit.inventory;

import dev.ember3d.core.PublicApi;

/** A {@link Container} was opened and its loot spawned (F3-046); the game keeps the opened state in its flags. */
@PublicApi
public record ContainerOpened(int entity) {
}
