package dev.ember3d.animation.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.animation.AnimationStateChanged;
import dev.ember3d.animation.AnimationStates;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** States and transitions on the dummy (F3-069, criteria 1, 3 and 5). */
class AnimationStatesTest {

    /** The example of the spec; the dummy has no clip for hanging. */
    static final String HERO = """
            { "version": 1,
              "parameters": { "speed": "float", "grounded": "bool", "rise": "float", "land": "trigger", "hang": "bool" },
              "initial": "move",
              "states": {
                "move": { "blend": "speed", "clips": [ { "at": 0, "clip": "Idle" },
                                                       { "at": 1.5, "clip": "Walking_A", "speed": 1.8 },
                                                       { "at": 5, "clip": "Running_A", "speed": 1.1 } ] },
                "rise": { "clip": "Jump_Start", "loop": false },
                "fall": { "clip": "Jump_Idle" },
                "land": { "clip": "Jump_Land", "loop": false },
                "hang": { "clip": "Cheer" } },
              "transitions": [
                { "from": "*",    "to": "hang", "when": "hang" },
                { "from": "hang", "to": "fall", "when": "!hang" },
                { "from": "move", "to": "rise", "when": "!grounded && rise > 0.5", "fade": 0.05 },
                { "from": "move", "to": "fall", "when": "!grounded" },
                { "from": "rise", "to": "fall", "when": "finished || rise < 0" },
                { "from": ["rise", "fall"], "to": "land", "when": "land" },
                { "from": "land", "to": "move", "when": "finished || speed > 1" } ] }""";

    private final Stage s = new Stage(null, null);
    private final List<String> changes = new ArrayList<>();

    private AnimationStates hero() {
        s.bus.onGlobal(AnimationStateChanged.class, c -> changes.add(c.from() + ">" + c.to()));
        AnimationStates states = s.states(HERO);
        states.set("grounded", true);
        return states;
    }

    private static String machine(String parameters, String transitions) {
        return "{ \"version\": 1, \"initial\": \"a\", \"parameters\": { " + parameters + " }, \"states\": {"
                + " \"a\": { \"clip\": \"Idle\" }, \"b\": { \"clip\": \"Throw\", \"loop\": false, \"fade\": 0.3 },"
                + " \"c\": { \"clip\": \"Cheer\" } }, \"transitions\": [ " + transitions + " ] }";
    }

    @Test
    void aRunWithAJumpAndALedgeGoesThroughTheStates() {
        AnimationStates states = hero();
        assertThat(states.state()).isNull();
        s.update(0.1f);
        assertThat(states.state()).isEqualTo("move");
        assertThat(s.animator.clip).isEqualTo("Idle");
        assertThat(s.animator.blend).isZero();
        states.set("speed", 0.75f);
        s.update(0.1f);
        assertThat(s.animator.blendClip).isEqualTo("Walking_A");
        assertThat(s.animator.blend).isEqualTo(0.5f);
        assertThat(s.animator.speed).isCloseTo(1.4f, within(1e-5f));
        states.set("speed", 3.25f);
        s.update(0.1f);
        assertThat(s.animator.clip).isEqualTo("Walking_A");
        assertThat(s.animator.blendClip).isEqualTo("Running_A");
        assertThat(s.animator.blend).isEqualTo(0.5f);
        assertThat(s.animator.speed).isCloseTo(1.45f, within(1e-5f));
        states.set("speed", 9f);
        s.update(0.1f);
        assertThat(s.animator.blend).isEqualTo(1f);
        assertThat(s.animator.speed).isCloseTo(1.1f, within(1e-5f));
        assertThat(states.state()).isEqualTo("move");
        states.set("grounded", false);
        states.set("rise", 5f);
        s.update(0.1f);
        assertThat(states.state()).isEqualTo("rise");
        assertThat(s.animator.fade).isEqualTo(0.05f);
        assertThat(s.animator.loop).isFalse();
        states.set("rise", -1f);
        s.update(0.1f);
        assertThat(states.state()).isEqualTo("fall");
        assertThat(s.animator.playing).isEqualTo("Jump_Idle");
        assertThat(s.animator.fade).isEqualTo(0.15f);
        states.set("grounded", true);
        states.set("speed", 0f);
        states.trigger("land");
        s.update(0.1f);
        assertThat(states.state()).isEqualTo("land");
        for (int i = 0; i < 8 && !states.state().equals("move"); i++) {
            s.update(0.1f);
        }
        assertThat(states.timeInState()).isZero();
        states.set("hang", true);
        s.update(0.1f);
        assertThat(states.state()).isEqualTo("hang");
        s.update(0.1f);
        assertThat(states.timeInState()).isCloseTo(0.1f, within(1e-5f));
        states.set("hang", false);
        s.update(0.1f);
        assertThat(changes).containsExactly("null>move", "move>rise", "rise>fall", "fall>land", "land>move",
                "move>hang", "hang>fall");
    }

    @Test
    void theFirstTrueTransitionOfTheFileIsTaken() {
        AnimationStates states = s.states(machine("\"x\": \"float\"", """
                { "from": "a", "to": "c", "when": "x > 2" }, { "from": "a", "to": "b", "when": "x > 1" },
                { "from": "a", "to": "c", "when": "x > 0" }"""));
        s.update(0.1f);
        states.set("x", 1.5f);
        s.update(0.1f);
        assertThat(states.state()).isEqualTo("b");
        assertThat(states.lastChange()).isEqualTo("a -> b by transitions[1]: x > 1");
        assertThat(s.animator.fade).as("that of the state").isEqualTo(0.3f);
    }

    @Test
    void aTriggerIsUsedOnceAndGoneAfterAnEvaluation() {
        AnimationStates states = s.states(machine("\"go\": \"trigger\", \"on\": \"bool\"", """
                { "from": "a", "to": "b", "when": "go && on" }, { "from": "b", "to": "c", "when": "go" },
                { "from": "c", "to": "a", "when": "go" }"""));
        s.update(0.1f);
        states.trigger("go");
        s.update(0.1f);
        states.set("on", true);
        s.update(0.1f);
        assertThat(states.state()).as("it was not kept").isEqualTo("a");
        states.trigger("go");
        states.trigger("go");
        s.update(0.1f);
        assertThat(states.state()).as("not used for a second one").isEqualTo("b");
    }

    @Test
    void aTriggerOutlivesAnotherTransitionInTheSameUpdate() {
        AnimationStates states = hero();
        s.update(0.1f);
        states.set("grounded", false);
        states.set("rise", 5f);
        s.update(0.1f);
        states.set("rise", -5f);   // the top and the landing in one long frame
        states.trigger("land");
        s.update(0.2f);
        assertThat(states.state()).isEqualTo("land");
        assertThat(changes).endsWith("rise>fall", "fall>land");
    }

    @Test
    void afterWaitsUntilTheConditionHasHeldThatLong() {
        AnimationStates states = s.states(machine("\"on\": \"bool\"",
                "{ \"from\": \"a\", \"to\": \"c\", \"when\": \"on\", \"after\": 0.25 }, "
                        + "{ \"from\": \"c\", \"to\": \"a\", \"after\": 0.35 }"));
        for (int i = 0; i < 10; i++) {
            s.update(0.1f);
        }
        states.set("on", true);
        s.update(0.1f);
        s.update(0.1f);
        states.set("on", false);
        s.update(0.1f);
        states.set("on", true);
        s.update(0.1f);
        s.update(0.1f);
        assertThat(states.state()).isEqualTo("a");
        s.update(0.1f);
        assertThat(states.state()).isEqualTo("c");
        s.update(0.1f);
        s.update(0.1f);
        s.update(0.1f);
        assertThat(states.state()).isEqualTo("c");
        s.update(0.1f);
        assertThat(states.state()).as("without a condition it counts the time in the state").isEqualTo("a");
    }

    @Test
    void finishedIsTheEndOfThisStatesClipAlsoWhenTheOneBeforeHadEnded() {
        AnimationStates states = s.states(machine("\"on\": \"bool\"",
                "{ \"from\": \"a\", \"to\": \"b\", \"when\": \"on\" }, "
                        + "{ \"from\": \"b\", \"to\": \"b\", \"when\": \"finished\" }"));
        states.set("on", true);
        s.withRootMotion();   // the clock runs in the fixed step, and a frame may have none
        s.bus.onGlobal(AnimationStateChanged.class, c -> changes.add(c.to()));
        for (int i = 0; i < 100; i++) {
            s.update(0.05f);
            s.update(0.05f);
            s.step(0.1f);
        }
        float length = s.set.clip("Throw").duration;
        assertThat(changes.size()).isBetween((int) (9f / length), (int) (10f / length) + 2);
    }

    @Test
    void goWorksAtAnyTimeAndUnknownNamesChangeNothing() {
        AnimationStates states = hero();
        states.go("hang", 0f);
        s.update(0.1f);
        s.update(0.1f);
        assertThat(changes).contains("move>hang").doesNotContain("move>fall");
        assertThat(states.lastChange()).contains("hang -> fall");
        states.go("land", 0.5f);
        s.update(0.1f);
        assertThat(states.state()).isEqualTo("land");
        assertThat(states.lastChange()).isEqualTo("fall -> land by go()");
        assertThat(s.animator.fade).isEqualTo(0.5f);
        states.go("nowhere", 0f);
        states.set("sped", 4f);
        states.set("speed", true);
        states.trigger("grounded");
        s.update(0.1f);
        assertThat(states.state()).isEqualTo("land");
        assertThat(states.get("speed")).isZero();
        assertThat(states.get("sped")).isZero();
        assertThat(states.has("sped")).isFalse();
    }

    @Test
    void transitionsInACircleStopAfterFour() {
        AnimationStates states = s.states(machine("\"on\": \"bool\"", """
                { "from": "a", "to": "b", "when": "on" }, { "from": "b", "to": "c", "when": "on" },
                { "from": "c", "to": "a", "when": "on" }"""));
        s.bus.onGlobal(AnimationStateChanged.class, c -> changes.add(c.to()));
        states.set("on", true);
        s.update(0.1f);
        s.update(0.1f);
        assertThat(changes).containsExactly("a", "b", "c", "a", "b");
    }

    @Test
    void aChangedFileWorksAtOnceAndKeepsTheStateAndABrokenOneIsLeftOut() {
        AnimationStates states = hero();
        s.update(0.1f);
        states.set("speed", 3f);
        states.set("hang", true);
        s.update(0.1f);
        s.update(0.1f);
        s.asm = new JsonReader().parse(HERO.replace("\"Cheer\"", "\"Throw\""));
        s.generation++;
        s.update(0.1f);
        assertThat(states.state()).isEqualTo("hang");
        assertThat(states.timeInState()).isCloseTo(0.2f, within(1e-5f));
        assertThat(states.get("speed")).isEqualTo(3f);
        assertThat(s.animator.clip).isEqualTo("Throw");
        s.asm = new JsonReader().parse("{ \"version\": 2 }");
        s.generation++;
        s.update(0.1f);
        assertThat(states.state()).isEqualTo("hang");
        s.asm = new JsonReader().parse(HERO.replace("hang", "hold"));   // the state is gone
        s.generation++;
        s.update(0.1f);
        assertThat(states.state()).isEqualTo("move");
    }

    @Test
    void anUpdateAllocatesNothing() {
        AnimationStates states = hero();
        s.update(0.1f);
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        var time = new dev.ember3d.core.internal.TimeState(1f / 60f);
        long best = Long.MAX_VALUE;
        for (int batch = 0; batch < 6; batch++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 2000; i++) {
                states.set("speed", i % 60 * 0.1f);
                states.set("rise", 0f);
                s.world.runPhase(dev.ember3d.core.Phase.UPDATE, time);
            }
            best = Math.min(best, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(best).as("bytes in 2,000 updates").isLessThan(100L);
    }
}
