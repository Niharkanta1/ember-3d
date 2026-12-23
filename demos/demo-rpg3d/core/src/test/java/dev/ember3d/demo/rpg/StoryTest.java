package dev.ember3d.demo.rpg;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import dev.ember3d.i18n.Strings;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.dialogue.Talk;
import dev.ember3d.kit.dialogue.Talker;
import dev.ember3d.kit.dialogue.Talks;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.WorldFlags;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Every knot of the story, with every choice, in both languages (F3-137, criterion 5). */
class StoryTest extends HeadlessDemo {

    private static final String[] PEOPLE = {"miller", "smith", "innkeeper", "herbs", "farmer", "baker", "guard",
            "child"};

    /** How far the player is with the quests when they talk. */
    private record State(String lantern, String herbs, int lanterns, int moonwort, String flag) {
    }

    private static final State[] STATES = {
        new State("UNKNOWN", "UNKNOWN", 0, 0, ""), new State("OPEN", "OPEN", 0, 0, ""),
        new State("OPEN", "OPEN", 1, 3, ""), new State("DONE", "DONE", 0, 0, "lantern.back"),
        new State("FAILED", "DONE", 1, 0, "lantern.kept")};

    private final Set<String> seen = new TreeSet<>();
    private final WorldFlags flags = new WorldFlags(events);
    private final Map<String, Integer> bag = new HashMap<>();
    private State at = STATES[0];
    private final int player;
    private final int other;

    StoryTest() throws Exception {
        player = person();
        other = person();
        world.add(other, new Talker()).story = "ink.hollow";
    }

    private int person() {
        int entity = world.create();
        world.add(entity, new Transform()).position.set(entity, 0f, 0f);
        world.add(entity, new Intent());
        return entity;
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "de"})
    void everyLineCanBeHeardAndEveryChoiceEnds(String language) {
        Strings strings = new Strings(assets, events, "en", true);
        strings.setLanguage(language);
        Talks talks = talks(strings);
        world.addSystem(talks);
        for (State state : STATES) {
            for (String who : PEOPLE) {
                for (String before : new String[] {"", who, "smith"}) {
                    all(talks, state, who, before);
                }
            }
        }
        Set<String> written = new TreeSet<>();
        read(assets.get(strings.localised("ink.hollow"), JsonValue.class), written);
        written.removeAll(seen);
        assertThat(written).as("lines that nobody can hear in " + language).isEmpty();
    }

    /** Tries all ways through a conversation: each from the start, as what was said changes what is said. */
    private void all(Talks talks, State state, String who, String before) {
        Deque<int[]> ways = new ArrayDeque<>();
        ways.add(new int[0]);
        while (!ways.isEmpty()) {
            int[] way = ways.remove();
            flags.clear();
            if (!state.flag.isEmpty()) {
                flags.set(state.flag, true);
            }
            bag.clear();
            bag.putAll(Map.of("lantern", state.lanterns, "herb", state.moonwort, "coin", 9));
            at = state;
            talks.load(new SaveData());   // nobody has said anything yet
            if (!before.isEmpty()) {
                talk(talks, before, new int[] {1});
            }
            int open = talk(talks, who, way);
            for (int i = 0; i < open; i++) {
                int[] next = Arrays.copyOf(way, way.length + 1);
                next[way.length] = i;
                ways.add(next);
            }
        }
    }

    /** Talks along a way, and to the end with the last choice if it stops before; how many choices are open there. */
    private int talk(Talks talks, String who, int[] way) {
        world.get(other, Talker.class).knot = who;
        assertThat(talks.start(player, other)).isTrue();
        int chosen = 0;
        int open = 0;
        for (int i = 0; talks.current() != null; i++) {
            assertThat(i).as("lines of " + who + " along " + Arrays.toString(way)).isLessThan(60);
            Talk talk = talks.current();
            seen.add((talk.speaker().isEmpty() ? "" : talk.speaker() + ": ") + talk.text());
            if (talk.choices().isEmpty()) {
                talk.next();
                continue;
            }
            seen.addAll(talk.choices());
            if (chosen < way.length) {
                talk.choose(Math.min(way[chosen++], talk.choices().size() - 1));
            } else {
                open = open == 0 ? talk.choices().size() : open;
                talk.choose(talk.choices().size() - 1);
            }
        }
        return open;
    }

    private Talks talks(Strings strings) {
        return new Talks(world, assets, events, strings, null, flags)
                .bind("count", args -> bag.getOrDefault((String) args[0], 0))
                .bind("give", args -> bag.merge((String) args[0], (Integer) args[1], Integer::sum))
                .bind("take", args -> bag.merge((String) args[0], -(Integer) args[1], Integer::sum))
                .bind("quest", args -> args[0].equals("lantern") ? at.lantern : at.herbs)
                .bind("startQuest", args -> true)
                .bind("advance", args -> true)
                .bind("trade", args -> true)
                .bind("sleep", args -> true);
    }

    /** The texts of a compiled story: lines with a speaker, and choices. */
    private static void read(JsonValue json, Set<String> out) {
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (v.isString() && v.asString().startsWith("^") && !v.asString().isBlank()) {
                String text = v.asString().substring(1).trim();
                if (text.length() > 1 && !text.matches("[a-z]+:[A-Za-z]+|[a-z.]+|[A-Z]+")) {   // no tags, no flags
                    out.add(text);
                }
            }
            if (v.isArray() || v.isObject()) {
                read(v, out);
            }
        }
    }

    /** Both languages have the same texts, and what is shown has a text. */
    @Test
    void theLanguagesHaveTheSameTexts() {
        List<String> keys = new ArrayList<>();
        for (String each : new String[] {"en", "de"}) {
            List<String> of = new ArrayList<>();
            JsonValue table = assets.get("strings." + each, JsonValue.class).get("strings");
            for (JsonValue v = table.child; v != null; v = v.next) {
                of.add(v.name);
                assertThat(v.asString()).as(each + " " + v.name).isNotBlank();
            }
            if (keys.isEmpty()) {
                keys = of;
            }
            assertThat(of).isEqualTo(keys);
        }
        assertThat(keys).contains("item.sword", "quest.lantern.find");
    }
}
