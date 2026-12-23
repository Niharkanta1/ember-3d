package dev.ember3d.kit.quests;

import dev.ember3d.core.PublicApi;

/** An objective of a quest came nearer or got farther (F3-134); it is met when {@code have} is {@code need}. */
@PublicApi
public record ObjectiveChanged(String quest, String objective, int have, int need) {
}
