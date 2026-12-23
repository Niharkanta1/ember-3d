package dev.ember3d.kit.quests;

import dev.ember3d.core.PublicApi;

/** A quest is over (F3-134). Hand out {@link Quest#rewards()} if it has not failed. */
@PublicApi
public record QuestFinished(String quest, boolean failed) {
}
