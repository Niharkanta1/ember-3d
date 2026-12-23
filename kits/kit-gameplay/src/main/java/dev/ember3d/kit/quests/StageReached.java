package dev.ember3d.kit.quests;

import dev.ember3d.core.PublicApi;

/** A quest went on to another stage than its first (F3-134). */
@PublicApi
public record StageReached(String quest, String stage) {
}
