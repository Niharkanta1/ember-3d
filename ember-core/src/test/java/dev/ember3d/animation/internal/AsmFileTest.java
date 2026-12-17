package dev.ember3d.animation.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Problems of state machine files (F3-069, criterion 4). */
class AsmFileTest {

    @Test
    void allProblemsAreReportedAtOnce() {
        List<String> problems = new ArrayList<>();
        AsmFile file = AsmFile.read("asm.bad", new JsonReader().parse("""
                { "version": 3, "start": "a", "initial": "x",
                  "parameters": { "speed": "number", "finished": "bool", "on": "bool", "two words": "bool", "hit": "trigger" },
                  "states": {
                    "a": { "clip": "Idle", "lop": true, "loop": 1 },
                    "a": { "clip": "Idle" },
                    "b": { "blend": "on", "clips": [ { "at": 0, "clip": "Idle" } ] },
                    "c": { "blend": "speed", "clips": [ { "at": 2, "clip": "Idle" }, { "at": 2, "clip": "Walk" }, { "clip": "Run" } ] },
                    "d": { "fade": -1 } },
                  "transitions": [
                    { "from": "a", "to": "z", "when": "on" },
                    { "from": ["a", "y"], "to": "b", "when": "on &" },
                    { "to": "b", "priority": 3 },
                    { "from": "a", "to": "b", "when": "hit", "after": 0.2 } ] }"""), problems, new ArrayList<>());
        assertThat(file).isNull();
        String all = String.join("\n", problems);
        assertThat(all).contains("unknown key \"start\"", "\"version\" must be 1", "parameters.speed: the type must be",
                "\"finished\" is always there", "parameters.two words: a name has letters",
                "states.a: unknown key \"lop\"", "states.a.loop: must be true or false",
                "states.a: there are two states", "states.b.blend: \"on\" is not a float parameter",
                "states.b.clips: a blend needs a list of at least two", "states.c.clips[1].at: must be greater",
                "states.c.clips[2].at: must be a number", "states.d.clip: must be a name",
                "states.d.fade: must be a number of at least 0", "initial: there is no state \"x\"",
                "transitions[0].to: there is no state \"z\"", "transitions[1].from: there is no state \"y\"",
                "transitions[1].when: expected && or ||", "at character 4 of \"on &\"",
                "transitions[2]: unknown key \"priority\"", "transitions[2].from: must be a state",
                "transitions[3].after: \"hit\" is a trigger");
        assertThat(problems).hasSize(21);
    }

    @Test
    void statesThatCannotBeReachedAreAWarning() {
        List<String> problems = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        AsmFile file = AsmFile.read("asm.a", new JsonReader().parse("""
                { "version": 1, "initial": "a", "states": {
                    "a": { "clip": "Idle" }, "b": { "clip": "Idle" }, "c": { "clip": "Idle" }, "d": { "clip": "Idle" } },
                  "transitions": [ { "from": "a", "to": "b", "after": 1 }, { "from": ["c", "b"], "to": "d" } ] }"""),
                problems, warnings);
        assertThat(problems).isEmpty();
        assertThat(file.initial().name()).isEqualTo("a");
        assertThat(warnings).singleElement().asString().contains("states.c: no transition leads there from \"a\"");
    }
}
