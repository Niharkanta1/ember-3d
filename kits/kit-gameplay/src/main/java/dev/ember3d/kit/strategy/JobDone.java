package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;

/** A job is finished (F3-149). */
@PublicApi
public record JobDone(int number, String kind, int place, int colonist) {
}
