package dev.ember3d.kit.quests;

import dev.ember3d.core.PublicApi;

/** A quest began, at its first stage (F3-134). */
@PublicApi
public record QuestStarted(String quest) {
}
