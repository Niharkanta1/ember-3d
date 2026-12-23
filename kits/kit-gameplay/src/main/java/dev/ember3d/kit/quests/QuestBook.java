package dev.ember3d.kit.quests;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The quests of a game as they are written (F3-134), from a {@code json} asset:
 * <pre>{@code
 * { "version": 1, "quests": [
 *   { "id": "lantern", "title": "quest.lantern", "rewards": { "coins": 30 }, "stages": [
 *     { "id": "find", "text": "quest.lantern.find", "objectives": [
 *       { "id": "lantern", "have": "item:lantern", "place": "crypt-door" },
 *       { "id": "rats", "count": "rat", "need": 5, "optional": true } ] },
 *     { "id": "return", "text": "quest.lantern.return", "choice": ["keep"], "objectives": [
 *       { "id": "told", "flag": "miller.has-lantern", "is": true } ] },
 *     { "id": "keep", "text": "quest.lantern.keep", "end": "failed" } ] } ] }
 * }</pre>
 * The stages follow each other as written; one that a {@code choice} names is left out and only reached when the game
 * says so. After the last one, or at one with {@code end}, the quest is over.
 */
@PublicApi
public final class QuestBook {

    /** One of {@code count}, {@code source} with {@code have}, or {@code flag} says what kind it is. */
    record ObjectiveDef(String id, String text, String count, String source, String have, String flag, Object is,
            int need, boolean optional, String place) {
    }

    /** @param end "done", "failed", or empty when the quest goes on */
    record StageDef(String id, String text, List<ObjectiveDef> objectives, List<String> choice, String end) {
    }

    record QuestDef(String id, String title, List<StageDef> stages, Map<String, Integer> rewards) {

        StageDef stage(String id) {
            for (StageDef each : stages) {
                if (each.id().equals(id)) {
                    return each;
                }
            }
            return null;
        }

        /** The stage that follows by itself, or null after the last. */
        StageDef after(StageDef stage) {
            for (int i = stages.indexOf(stage) + 1; i < stages.size(); i++) {
                if (!chosen(stages.get(i).id())) {
                    return stages.get(i);
                }
            }
            return null;
        }

        private boolean chosen(String id) {
            for (StageDef each : stages) {
                if (each.choice().contains(id)) {
                    return true;
                }
            }
            return false;
        }

        List<String> stageIds() {
            return stages.stream().map(StageDef::id).toList();
        }
    }

    private final String source;
    private final Map<String, QuestDef> quests;

    private QuestBook(String source, Map<String, QuestDef> quests) {
        this.source = source;
        this.quests = quests;
    }

    /**
     * Reads a quest file.
     *
     * @param source its name for messages
     * @throws IllegalArgumentException naming everything that is wrong in it, a line each
     */
    public static QuestBook parse(JsonValue json, String source) {
        Reader reader = new Reader(source);
        Map<String, QuestDef> quests = reader.read(json);
        if (!reader.wrong.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", reader.wrong));
        }
        return new QuestBook(source, quests);
    }

    /** Whether this looks like a quest file at all. */
    public static boolean isQuests(JsonValue json) {
        return json != null && json.isObject() && json.has("version") && json.has("quests")
                && json.get("quests").isArray();
    }

    /**
     * This book and another in one, for a game with several files.
     *
     * @throws IllegalArgumentException if both have a quest of the same ID
     */
    public QuestBook with(QuestBook other) {
        Map<String, QuestDef> all = new LinkedHashMap<>(quests);
        for (QuestDef each : other.quests.values()) {
            if (all.put(each.id(), each) != null) {
                throw new IllegalArgumentException("Quest \"" + each.id() + "\" is in " + source + " and in "
                        + other.source);
            }
        }
        return new QuestBook(source + ", " + other.source, all);
    }

    /** The IDs of all quests, as written. */
    public Set<String> ids() {
        return Collections.unmodifiableSet(quests.keySet());
    }

    /**
     * What may be wrong though the game can play it: stages that nobody reaches, texts and places that are not there.
     *
     * @param text  whether a string ID is known; only asked for what looks like one: with a dot and without a space
     * @param place whether some map has a spawn point of this tag
     */
    public List<String> problems(Predicate<String> text, Predicate<String> place) {
        List<String> out = new ArrayList<>();
        for (QuestDef quest : quests.values()) {
            String who = source + ": quest \"" + quest.id() + "\"";
            text(quest.title(), text, who, out);
            Set<StageDef> reached = new LinkedHashSet<>();
            reach(quest, quest.stages().get(0), reached);
            for (StageDef stage : quest.stages()) {
                String where = who + ", stage \"" + stage.id() + "\"";
                if (!reached.contains(stage)) {
                    out.add(where + ": nobody reaches it");
                }
                text(stage.text(), text, where, out);
                for (ObjectiveDef each : stage.objectives()) {
                    String what = where + ", objective \"" + each.id() + "\"";
                    text(each.text(), text, what, out);
                    if (!each.place().isEmpty() && !place.test(each.place())) {
                        out.add(what + ": no map has a spawn point \"" + each.place() + "\"");
                    }
                }
            }
        }
        return out;
    }

    private static void text(String id, Predicate<String> known, String where, List<String> out) {
        if (id.indexOf('.') > 0 && !id.endsWith(".") && id.indexOf(' ') < 0 && !known.test(id)) {
            out.add(where + ": there is no text \"" + id + "\"");
        }
    }

    private static void reach(QuestDef quest, StageDef stage, Set<StageDef> reached) {
        if (stage == null || !reached.add(stage) || !stage.end().isEmpty()) {
            return;
        }
        reach(quest, quest.after(stage), reached);
        for (String each : stage.choice()) {
            reach(quest, quest.stage(each), reached);
        }
    }

    /** @throws IllegalArgumentException for an unknown quest */
    QuestDef get(String id) {
        QuestDef quest = quests.get(id);
        if (quest == null) {
            throw new IllegalArgumentException("Unknown quest \"" + id + "\" (known: " + quests.keySet() + ")");
        }
        return quest;
    }

    /** Reads a file and notes all that is wrong, not only the first. */
    private static final class Reader {
        final List<String> wrong = new ArrayList<>();
        private final String source;

        Reader(String source) {
            this.source = source;
        }

        Map<String, QuestDef> read(JsonValue json) {
            Map<String, QuestDef> out = new LinkedHashMap<>();
            if (!isQuests(json)) {
                wrong.add(source + ": expected { \"version\": 1, \"quests\": [ ... ] }");
                return out;
            }
            if (json.getInt("version", 0) != 1) {
                wrong.add(source + ": version " + json.getInt("version", 0) + " is not known; this engine reads 1");
            }
            int number = 0;
            for (JsonValue v = json.get("quests").child; v != null; v = v.next) {
                number++;
                String id = id(v, source + ": quest " + number, out.keySet());
                String where = source + ": quest \"" + id + "\"";
                List<StageDef> stages = stages(v.get("stages"), where);
                Map<String, Integer> rewards = new LinkedHashMap<>();
                JsonValue given = v.get("rewards");
                for (JsonValue r = given == null ? null : given.child; r != null; r = r.next) {
                    if (r.isNumber()) {
                        rewards.put(r.name, r.asInt());
                    } else {
                        wrong.add(where + ": reward \"" + r.name + "\" must be a number");
                    }
                }
                if (!stages.isEmpty()) {
                    out.put(id, new QuestDef(id, v.getString("title", ""), stages,
                            Collections.unmodifiableMap(rewards)));
                }
            }
            return out;
        }

        private String id(JsonValue v, String where, Set<String> taken) {
            String id = v.isObject() ? v.getString("id", "") : "";
            if (id.isBlank() || id.indexOf(',') >= 0) {
                wrong.add(where + " needs an id without a comma");
                return where;
            }
            if (taken.contains(id)) {
                wrong.add(where + ": the id \"" + id + "\" is taken");
            }
            return id;
        }

        private List<StageDef> stages(JsonValue list, String quest) {
            List<StageDef> out = new ArrayList<>();
            if (list == null || !list.isArray() || list.child == null) {
                wrong.add(quest + " needs stages");
                return out;
            }
            Set<String> ids = new HashSet<>();
            int number = 0;
            for (JsonValue v = list.child; v != null; v = v.next) {
                number++;
                String id = id(v, quest + ", stage " + number, ids);
                ids.add(id);
                String where = quest + ", stage \"" + id + "\"";
                List<String> choice = new ArrayList<>();
                JsonValue named = v.get("choice");
                if (named != null && !named.isArray()) {
                    wrong.add(where + ": choice must be a list, such as [\"keep\"]");
                }
                for (JsonValue c = named == null ? null : named.child; c != null; c = c.next) {
                    choice.add(c.asString());
                }
                String end = v.getString("end", "");
                if (!end.isEmpty() && !end.equals("done") && !end.equals("failed")) {
                    wrong.add(where + ": end must be done or failed (was \"" + end + "\")");
                }
                List<ObjectiveDef> objectives = objectives(v.get("objectives"), where);
                if (!end.isEmpty() && (!objectives.isEmpty() || !choice.isEmpty())) {
                    wrong.add(where + ": the quest ends here, so it can have no objectives and no choice");
                }
                out.add(new StageDef(id, v.getString("text", ""), objectives, List.copyOf(choice), end));
            }
            for (StageDef stage : out) {
                for (String each : stage.choice()) {
                    if (!ids.contains(each)) {
                        wrong.add(quest + ", stage \"" + stage.id() + "\": choice names the stage \"" + each
                                + "\", which does not exist");
                    } else if (each.equals(out.get(0).id())) {
                        wrong.add(quest + ", stage \"" + stage.id() + "\": choice names the first stage");
                    }
                }
            }
            return out;
        }

        private List<ObjectiveDef> objectives(JsonValue list, String stage) {
            List<ObjectiveDef> out = new ArrayList<>();
            Set<String> ids = new HashSet<>();
            int number = 0;
            for (JsonValue v = list == null ? null : list.child; v != null; v = v.next) {
                number++;
                String id = id(v, stage + ", objective " + number, ids);
                ids.add(id);
                String where = stage + ", objective \"" + id + "\"";
                String count = v.getString("count", "");
                String have = v.getString("have", "");
                String flag = v.getString("flag", "");
                int kinds = (count.isEmpty() ? 0 : 1) + (have.isEmpty() ? 0 : 1) + (flag.isEmpty() ? 0 : 1);
                if (kinds != 1) {
                    wrong.add(where + " needs one of count, have and flag");
                    continue;
                }
                int colon = have.indexOf(':');
                if (!have.isEmpty() && (colon < 1 || colon == have.length() - 1)) {
                    wrong.add(where + ": have must be <source>:<name>, such as item:lantern (was \"" + have + "\")");
                    continue;
                }
                int need = v.getInt("need", 1);
                if (need < 1 || !flag.isEmpty() && v.has("need")) {
                    wrong.add(where + (need < 1 ? ": need must be 1 or more" : ": a flag has no need; use is"));
                }
                JsonValue is = v.get("is");
                Object wanted = is == null || is.isBoolean() ? (Object) (is == null || is.asBoolean())
                        : is.isLong() ? (Object) is.asInt() : is.asString();
                out.add(new ObjectiveDef(id, v.getString("text", ""), count, have.isEmpty() ? "" : have.substring(0,
                        colon), have.substring(colon + 1), flag, wanted, need, v.getBoolean("optional", false),
                        v.getString("place", "")));
            }
            return List.copyOf(out);
        }
    }
}
