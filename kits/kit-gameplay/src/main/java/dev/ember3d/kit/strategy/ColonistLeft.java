package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;

/** A colonist had nothing to eat for too long and is gone (F3-149). */
@PublicApi
public record ColonistLeft(int entity, String name) {
}
