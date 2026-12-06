package dev.ember3d.kit.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.core.LogConfig;
import dev.ember3d.core.LogSink;
import dev.ember3d.ecs.World;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Brains (F3-030), criterion 4. */
class BrainSystemTest extends AiTestBase {

    final List<String> calls = new ArrayList<>();
    final List<String> warnings = new ArrayList<>();
    final LogSink sink = (level, category, message, error) -> {
        if (category.equals("ai")) {
            warnings.add(level + " " + category + " " + message);
        }
    };

    /** A state that records its calls and moves on to {@code next} after {@code seconds}. */
    AiState recording(String name, float seconds, String next) {
        return new AiState() {
            @Override
            public void enter(int entity, World w) {
                calls.add("enter " + name + " " + entity);
            }

            @Override
            public String update(int entity, World w, float delta) {
                calls.add("update " + name);
                return w.get(entity, Brain.class).stateTime + delta >= seconds - 1e-4f ? next : null;
            }

            @Override
            public void exit(int entity, World w) {
                calls.add("exit " + name + " " + entity);
            }
        };
    }

    @BeforeEach
    void captureLog() {
        LogConfig.removeSink(LogConfig.consoleSink());
        LogConfig.addSink(sink);
    }

    @AfterEach
    void restoreLog() {
        LogConfig.resetToDefaults();
    }

    int brain(String state) {
        int e = world.create();
        world.add(e, new Brain()).state = state;
        return e;
    }

    @Test
    void aBrainEntersItsStateOnTheFirstUpdateAndFollowsTheReturnedName() {
        brains.state("a", recording("a", 3f / 60f, "b")).state("b", recording("b", 100f, null));
        int e = brain("a");
        frames(1);
        assertThat(calls).containsExactly("enter a " + e, "update a");
        Brain b = world.get(e, Brain.class);
        assertThat(b.stateTime).isCloseTo(1f / 60f, within(1e-5f));
        frames(2);   // the third update returns "b": exit, enter, at once
        assertThat(calls).endsWith("update a", "exit a " + e, "enter b " + e);
        assertThat(b.state).isEqualTo("b");
        assertThat(b.stateTime).isZero();
        frames(1);
        assertThat(calls).endsWith("update b");
        assertThat(b.stateTime).isCloseTo(1f / 60f, within(1e-5f));
    }

    @Test
    void changeSwitchesAtTheNextStepAndStatesAreShared() {
        brains.state("a", recording("a", 100f, null)).state("b", recording("b", 100f, null));
        int one = brain("a");
        int two = brain("a");
        frames(5);
        world.get(one, Brain.class).change("b");
        frames(1);
        assertThat(calls).containsSubsequence("exit a " + one, "enter b " + one, "update b");
        assertThat(world.get(one, Brain.class).state).isEqualTo("b");
        assertThat(world.get(two, Brain.class).state).isEqualTo("a");
        assertThat(world.get(two, Brain.class).stateTime).isCloseTo(6f / 60f, within(1e-4f));

        world.get(two, Brain.class).state = "b";   // setting the field directly works too
        frames(1);
        assertThat(calls).containsSubsequence("exit a " + two, "enter b " + two);
    }

    @Test
    void anUnknownStateIsLoggedOnceAndTheBrainWaitsForAChange() {
        brains.state("a", recording("a", 100f, null));
        int e = brain("nowhere");
        brain("nowhere");
        frames(10);
        assertThat(calls).isEmpty();
        assertThat(warnings).hasSize(1);
        assertThat(warnings.get(0)).startsWith("WARN ai ").contains("\"nowhere\"").contains("[a]");
        world.get(e, Brain.class).change("a");
        frames(1);
        assertThat(calls).containsExactly("enter a " + e, "update a");

        brain("");   // an idle brain: quiet
        frames(5);
        assertThat(warnings).hasSize(1);
    }

    @Test
    void aStateThatReturnsItsOwnNameStaysWithoutReentering() {
        brains.state("a", new AiState() {
            @Override
            public void enter(int entity, World w) {
                calls.add("enter");
            }

            @Override
            public String update(int entity, World w, float delta) {
                return "a";
            }
        });
        int e = brain("a");
        frames(10);
        assertThat(calls).containsExactly("enter");
        assertThat(world.get(e, Brain.class).stateTime).isCloseTo(10f / 60f, within(1e-4f));
    }
}
