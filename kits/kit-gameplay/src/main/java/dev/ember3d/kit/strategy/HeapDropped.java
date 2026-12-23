package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;

/** Goods lie on the ground now (F3-149); the game gives the entity a model. */
@PublicApi
public record HeapDropped(int entity, String kind, int amount) {
}
