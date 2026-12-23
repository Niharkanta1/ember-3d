package dev.ember3d.kit.quests;

import dev.ember3d.core.Log;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.common.TriggerZone;
import dev.ember3d.kit.common.ZoneEntered;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.WorldFlags;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.ToIntFunction;

/**
 * Which quests are open and how far they are (F3-134):
 * <pre>{@code
 * QuestLog log = new QuestLog(world(), QuestBook.parse(json, "village"), context.flags(), context.events())
 *         .source("item", inventory::count);
 * world().addSystem(log);
 * log.start("lantern");
 * context.events().on(Died.class, e -> log.tell(world().name(e.entity()), 1));
 * }</pre>
 * What counts is told by {@link #tell}; what one has and what flags say is looked at each step, as long as its stage
 * lasts. Entering a trigger zone tells {@code zone:<name of the zone>} by itself. When all is done that must be, the
 * next stage follows at once. Events come in order: {@link ObjectiveChanged}, then {@link StageReached} or {@link
 * QuestFinished}.
 */
@PublicApi
public final class QuestLog extends EntitySystem {

    private static final Log LOG = Log.get("kit.quests");

    private final QuestBook book;
    private final WorldFlags flags;
    private final EventBus events;
    private final Map<String, ToIntFunction<String>> sources = new LinkedHashMap<>();
    /** All that were ever started, in that order. */
    private final Map<String, Quest> quests = new LinkedHashMap<>();
    private final List<Quest> open = new ArrayList<>();
    private String followed = "";

    public QuestLog(World world, QuestBook book, WorldFlags flags, EventBus events) {
        super(Phase.FIXED, world.family(TriggerZone.class));
        this.book = Objects.requireNonNull(book, "book");
        this.flags = Objects.requireNonNull(flags, "flags");
        this.events = Objects.requireNonNull(events, "events");
        events.on(ZoneEntered.class, e -> tell("zone:" + e.name(), 1));
    }

    /**
     * Where objectives with {@code "have": "prefix:name"} ask how much there is; asked every step. Say it before
     * {@link #start} and {@link #load}. Returns this.
     */
    public QuestLog source(String prefix, ToIntFunction<String> amount) {
        sources.put(Objects.requireNonNull(prefix, "prefix"), Objects.requireNonNull(amount, "amount"));
        return this;
    }

    /**
     * Begins a quest; what is there already counts at once.
     *
     * @return false if it was started before, whatever became of it
     * @throws IllegalArgumentException for an unknown quest, or one that asks a source that was not given
     */
    public boolean start(String quest) {
        QuestBook.QuestDef def = book.get(quest);
        if (quests.containsKey(quest)) {
            return false;
        }
        askable(def);
        Quest begun = new Quest(def);
        begun.state = QuestState.OPEN;
        begun.enter(def.stages().get(0));
        quests.put(quest, begun);
        open.add(begun);
        if (followed.isEmpty() || state(followed) != QuestState.OPEN) {
            followed = quest;
        }
        begun.moving = true;   // what the hearers of the event do is taken up after it
        try {
            events.publish(new QuestStarted(quest));
        } finally {
            begun.moving = false;
        }
        if (begun.state != QuestState.OPEN) {
            return true;   // a hearer of the event ended it
        }
        if (!begun.stage.end().isEmpty()) {
            finish(begun, begun.stage.end().equals("failed"));
        } else {
            look(begun);
            move(begun);
        }
        return true;
    }

    private void askable(QuestBook.QuestDef def) {
        for (QuestBook.StageDef stage : def.stages()) {
            for (QuestBook.ObjectiveDef each : stage.objectives()) {
                if (!each.source().isEmpty() && !sources.containsKey(each.source())) {
                    throw new IllegalArgumentException("Quest \"" + def.id() + "\", objective \"" + each.id()
                            + "\" asks \"" + each.source() + "\", which no source answers (known: " + sources.keySet()
                            + ")");
                }
            }
        }
    }

    /** Something happened so many times, for all open quests that count it now. */
    public void tell(String what, int amount) {
        if (amount <= 0) {
            return;
        }
        int count = open.size();   // one that begins because of this does not count it
        for (int i = 0; i < count; i++) {
            Quest quest = open.get(i);
            if (quest.state != QuestState.OPEN) {
                continue;
            }
            List<Objective> all = quest.objectives;
            QuestBook.StageDef stage = quest.stage;
            for (int k = 0; k < all.size() && quest.stage == stage; k++) {
                Objective each = all.get(k);
                if (each.def.count().equals(what)) {
                    set(quest, each, (int) Math.min(each.need(), (long) each.have + amount));
                }
            }
            move(quest);
        }
    }

    /**
     * Sends a quest to the stage that follows, or to one that the stage's {@code choice} names, whatever is met.
     *
     * @return false if it is not open or cannot go there from where it is
     * @throws IllegalArgumentException for an unknown quest or stage
     */
    public boolean advance(String quest, String stage) {
        QuestBook.QuestDef def = book.get(quest);
        QuestBook.StageDef to = def.stage(stage);
        if (to == null) {
            throw new IllegalArgumentException("Quest \"" + quest + "\" has no stage \"" + stage + "\"; it has "
                    + def.stageIds());
        }
        Quest open = quests.get(quest);
        if (open == null || open.state != QuestState.OPEN
                || to != def.after(open.stage) && !open.stage.choice().contains(stage)) {
            return false;
        }
        open.sent = to;
        move(open);
        return true;
    }

    /** Ends an open quest as failed; another one stays as it is. */
    public void fail(String quest) {
        end(quest, true);
    }

    /** Ends an open quest as done, whatever is left to do; another one stays as it is. */
    public void finish(String quest) {
        end(quest, false);
    }

    private void end(String quest, boolean failed) {
        book.get(quest);
        Quest found = quests.get(quest);
        if (found != null && found.state == QuestState.OPEN) {
            finish(found, failed);
        }
    }

    // ---- What there is ----

    /** @throws IllegalArgumentException for an unknown quest */
    public QuestState state(String quest) {
        book.get(quest);
        Quest found = quests.get(quest);
        return found == null ? QuestState.UNKNOWN : found.state;
    }

    /**
     * A quest that was started, or null.
     *
     * @throws IllegalArgumentException for an unknown quest
     */
    public Quest quest(String id) {
        book.get(id);
        return quests.get(id);
    }

    /** All that were ever started, in that order, for a journal; not to be changed. */
    public Collection<Quest> quests() {
        return Collections.unmodifiableCollection(quests.values());
    }

    /** Chooses the quest that the game points to; null or an ended one: the oldest open one. */
    public void follow(String quest) {
        followed = quest == null ? "" : book.get(quest).id();
    }

    /** The quest that the game points to, or null if none is open. */
    public Quest followed() {
        Quest chosen = quests.get(followed);
        if (chosen != null && chosen.state == QuestState.OPEN) {
            return chosen;
        }
        for (int i = 0; i < open.size(); i++) {
            if (open.get(i).state == QuestState.OPEN) {
                return open.get(i);
            }
        }
        return null;
    }

    // ---- Going on ----

    @Override
    protected void process(int entity, float delta) {
        // the quests are looked at once a step
    }

    @Override
    protected void begin() {
        int count = open.size();
        for (int i = 0; i < count; i++) {
            Quest quest = open.get(i);
            if (quest.state == QuestState.OPEN) {
                look(quest);
                move(quest);
            }
        }
        for (int i = open.size() - 1; i >= 0; i--) {
            if (open.get(i).state != QuestState.OPEN) {
                open.remove(i);
            }
        }
    }

    /** Asks what the stage's objectives want to know. */
    private void look(Quest quest) {
        QuestBook.StageDef stage = quest.stage;
        List<Objective> all = quest.objectives;
        for (int i = 0; i < all.size() && quest.stage == stage && quest.state == QuestState.OPEN; i++) {
            set(quest, all.get(i), amount(all.get(i)));
        }
    }

    private int amount(Objective objective) {
        QuestBook.ObjectiveDef def = objective.def;
        if (!def.source().isEmpty()) {
            return Math.max(0, Math.min(def.need(), sources.get(def.source()).applyAsInt(def.have())));
        }
        if (!def.flag().isEmpty()) {
            return says(def) ? 1 : 0;
        }
        return objective.have;
    }

    private boolean says(QuestBook.ObjectiveDef def) {
        if (def.is() instanceof Boolean wanted) {
            return flags.getBool(def.flag(), false) == wanted;
        }
        if (def.is() instanceof Integer wanted) {
            return flags.getInt(def.flag(), 0) == wanted;
        }
        return def.is().equals(flags.getString(def.flag(), ""));
    }

    private void set(Quest quest, Objective objective, int have) {
        if (have != objective.have) {
            objective.have = have;
            events.publish(new ObjectiveChanged(quest.id(), objective.id(), have, objective.need()));
        }
    }

    /** Goes on through all stages that are met or that the game sent it to. */
    private void move(Quest quest) {
        if (quest.moving) {
            return;   // the one that is at it goes on
        }
        quest.moving = true;
        try {
            while (quest.state == QuestState.OPEN && (quest.sent != null || quest.met())) {
                QuestBook.StageDef next = quest.sent != null ? quest.sent : quest.def.after(quest.stage);
                quest.sent = null;
                if (next == null) {
                    finish(quest, false);
                    return;
                }
                quest.passed.add(quest.stage.id());
                quest.enter(next);
                events.publish(new StageReached(quest.id(), next.id()));
                if (quest.state == QuestState.OPEN && !next.end().isEmpty()) {
                    finish(quest, next.end().equals("failed"));
                } else {
                    look(quest);
                }
            }
        } finally {
            quest.moving = false;
        }
    }

    private void finish(Quest quest, boolean failed) {
        quest.state = failed ? QuestState.FAILED : QuestState.DONE;
        quest.sent = null;
        events.publish(new QuestFinished(quest.id(), failed));
    }

    // ---- Saving ----

    /** Writes every quest that was started: its state, stage and what was counted. */
    public void save(SaveData into) {
        into.set("followed", followed);
        SaveData all = new SaveData();
        for (Quest quest : quests.values()) {
            SaveData one = new SaveData().set("state", quest.state.name()).set("stage", quest.stage.id())
                    .set("passed", String.join(",", quest.passed));
            SaveData counts = new SaveData();
            for (Objective each : quest.objectives) {
                if (!each.def.count().isEmpty() && each.have > 0) {
                    counts.set(each.id(), each.have);
                }
            }
            all.set(quest.id(), one.set("counts", counts));
        }
        into.set("quests", all);
    }

    /**
     * Goes back to what {@link #save} wrote and publishes nothing; load the flags and what the sources answer before.
     * A quest that the file no longer has is dropped, and one whose stage is gone goes back to the last stage before
     * it that is still there; both with a warning.
     *
     * @throws IllegalArgumentException if a quest asks a source that was not given
     */
    public void load(SaveData from) {
        quests.clear();
        open.clear();
        followed = "";
        SaveData all = from.has("quests") ? from.child("quests") : new SaveData();
        for (String id : all.keys()) {
            if (!book.ids().contains(id)) {
                LOG.warn("The save has the quest \"" + id + "\", which is gone; it is dropped");
                continue;
            }
            Quest quest = new Quest(book.get(id));
            askable(quest.def);
            restore(quest, all.child(id));
            quests.put(id, quest);
            if (quest.state == QuestState.OPEN) {
                open.add(quest);
            }
        }
        String last = from.getString("followed", "");
        followed = book.ids().contains(last) ? last : "";
    }

    private void restore(Quest quest, SaveData from) {
        quest.state = QuestState.OPEN;
        for (QuestState each : QuestState.values()) {
            if (each.name().equals(from.getString("state", ""))) {
                quest.state = each;
            }
        }
        for (String each : from.getString("passed", "").split(",")) {
            if (quest.def.stage(each) != null) {
                quest.passed.add(each);
            }
        }
        String was = from.getString("stage", "");
        QuestBook.StageDef stage = quest.def.stage(was);
        if (stage == null || quest.state == QuestState.OPEN && !stage.end().isEmpty()) {
            stage = quest.passed.isEmpty() ? quest.def.stages().get(0)
                    : quest.def.stage(quest.passed.remove(quest.passed.size() - 1));
            LOG.warn("The stage \"" + was + "\" of the quest \"" + quest.id() + "\" is gone; it goes on from \""
                    + stage.id() + "\"");
        }
        quest.enter(stage);
        SaveData counts = from.has("counts") ? from.child("counts") : new SaveData();
        for (Objective each : quest.objectives) {
            each.have = !each.def.count().isEmpty() ? Math.min(each.need(), counts.getInt(each.id(), 0))
                    : quest.state == QuestState.OPEN ? amount(each) : each.need();
        }
    }
}
