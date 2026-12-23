package dev.ember3d.kit.quests;

import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** A quest of the {@link QuestLog} as it stands now (F3-134), for a journal or a marker; it changes with the game. */
@PublicApi
public final class Quest {

    final QuestBook.QuestDef def;
    QuestState state = QuestState.UNKNOWN;
    QuestBook.StageDef stage;
    /** The stages before this one, in the order they were in. */
    final List<String> passed = new ArrayList<>();
    final List<Objective> objectives = new ArrayList<>();
    private final List<Objective> view = Collections.unmodifiableList(objectives);
    /** Where the game sent it, until it is there. */
    QuestBook.StageDef sent;
    /** Its events are being told; what their hearers do is taken up afterwards. */
    boolean moving;

    Quest(QuestBook.QuestDef def) {
        this.def = def;
        this.stage = def.stages().get(0);
    }

    public String id() {
        return def.id();
    }

    /** A string ID or a text. */
    public String title() {
        return def.title();
    }

    public QuestState state() {
        return state;
    }

    /** The stage it is at, or ended at. */
    public String stage() {
        return stage.id();
    }

    /** What the stage is about, a string ID or a text. */
    public String text() {
        return stage.text();
    }

    /** The stage's objectives; the list changes with the stage. */
    public List<Objective> objectives() {
        return view;
    }

    /** The first objective that is still to do, those that can be left out last; null if there is none. */
    public Objective next() {
        Objective optional = null;
        for (int i = 0; i < objectives.size(); i++) {
            Objective each = objectives.get(i);
            if (!each.met() && !each.optional()) {
                return each;
            }
            optional = optional == null && !each.met() ? each : optional;
        }
        return optional;
    }

    /** What the file promises: names and amounts for the game to hand out. */
    public Map<String, Integer> rewards() {
        return def.rewards();
    }

    void enter(QuestBook.StageDef next) {
        stage = next;
        objectives.clear();
        for (QuestBook.ObjectiveDef each : next.objectives()) {
            objectives.add(new Objective(each));
        }
    }

    /** Whether the stage is over; one without anything that must be done waits for the game. */
    boolean met() {
        boolean any = false;
        for (int i = 0; i < objectives.size(); i++) {
            Objective each = objectives.get(i);
            if (!each.optional()) {
                any = true;
                if (!each.met()) {
                    return false;
                }
            }
        }
        return any;
    }
}
