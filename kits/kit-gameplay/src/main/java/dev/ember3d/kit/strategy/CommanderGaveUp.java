package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;

/** A computer player has nothing left to win with (F3-150). */
@PublicApi
public record CommanderGaveUp(int team) {
}
