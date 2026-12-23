package dev.ember3d.kit.quests;

import dev.ember3d.core.PublicApi;

/** How far a quest is (F3-134). */
@PublicApi
public enum QuestState {
    /** Not started yet. */
    UNKNOWN,
    OPEN,
    DONE,
    FAILED
}
