package dev.ember3d.kit.quests;

import dev.ember3d.core.PublicApi;

/** One thing to do in a stage of a {@link Quest} (F3-134), as it stands now. */
@PublicApi
public final class Objective {

    final QuestBook.ObjectiveDef def;
    int have;

    Objective(QuestBook.ObjectiveDef def) {
        this.def = def;
    }

    public String id() {
        return def.id();
    }

    /** What to do, a string ID or a text; empty: the stage's text says it. */
    public String text() {
        return def.text();
    }

    /** How much of it is done, at most {@link #need()}. */
    public int have() {
        return have;
    }

    /** 1 for what is only done or not. */
    public int need() {
        return def.need();
    }

    public boolean met() {
        return have >= def.need();
    }

    /** Whether the stage goes on without it. */
    public boolean optional() {
        return def.optional();
    }

    /** Where to do it, the tag of a spawn point, or empty. */
    public String place() {
        return def.place();
    }
}
