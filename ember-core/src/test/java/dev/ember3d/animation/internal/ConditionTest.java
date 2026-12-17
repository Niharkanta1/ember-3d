package dev.ember3d.animation.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What {@code when} can say (F3-069), from Ember2D's {@code AsmTest}. */
class ConditionTest {

    private final AsmFile file = AsmFile.read("asm.test", new JsonReader().parse("""
            { "version": 1, "initial": "a", "states": { "a": { "clip": "Idle" } },
              "parameters": { "speed": "float", "rise": "float", "on": "bool", "hit": "trigger" } }"""),
            new ArrayList<>(), new ArrayList<>());

    /** With finished, speed, rise, on and hit. */
    private boolean holds(String text, float... values) {
        List<String> problems = new ArrayList<>();
        Condition c = Condition.read(text, file, "when", problems);
        assertThat(problems).isEmpty();
        float[] all = new float[5];
        System.arraycopy(values, 0, all, 0, values.length);
        return c.holds(all);
    }

    private String problem(String text) {
        List<String> problems = new ArrayList<>();
        assertThat(Condition.read(text, file, "when", problems)).isNull();
        assertThat(problems).hasSize(1);
        return problems.get(0);
    }

    @Test
    void theSixComparisons() {
        for (float v : new float[] {-1f, 0.5f, 2f}) {
            assertThat(holds("speed < 0.5", 0f, v)).isEqualTo(v < 0.5f);
            assertThat(holds("speed<=0.5", 0f, v)).isEqualTo(v <= 0.5f);
            assertThat(holds("speed > 0.5", 0f, v)).isEqualTo(v > 0.5f);
            assertThat(holds("speed >= .5", 0f, v)).isEqualTo(v >= 0.5f);
            assertThat(holds("speed == 0.5", 0f, v)).isEqualTo(v == 0.5f);
            assertThat(holds(" speed != 5e-1 ", 0f, v)).isEqualTo(v != 0.5f);
            assertThat(holds("speed > -1", 0f, v)).isEqualTo(v > -1f);
        }
        assertThat(holds("speed > rise", 0f, 2f, 1f)).isTrue();
        assertThat(holds("speed > rise", 0f, 1f, 1f)).isFalse();
    }

    @Test
    void andBindsTighterThanOrAndBracketsComeFirst() {
        for (int i = 0; i < 8; i++) {
            boolean finished = (i & 1) != 0;
            boolean on = (i & 2) != 0;
            boolean hit = (i & 4) != 0;
            float[] v = {finished ? 1f : 0f, 0f, 0f, on ? 1f : 0f, hit ? 1f : 0f};
            assertThat(holds("finished || on && hit", v)).isEqualTo(finished || on && hit);
            assertThat(holds("(finished || on) && hit", v)).isEqualTo((finished || on) && hit);
            assertThat(holds("!finished && !(on || hit)", v)).isEqualTo(!finished && !(on || hit));
            assertThat(holds("!!on && (hit || (finished && !on) || speed == 0)", v)).isEqualTo(on);
            assertThat(holds("on && hit || finished && !hit || !on && !finished", v))
                    .isEqualTo(on && hit || finished && !hit || !on && !finished);
        }
    }

    @Test
    void whatCannotBeReadSaysWhere() {
        assertThat(problem("sped > 1")).isEqualTo("when: unknown parameter \"sped\" (known: speed, rise, on, hit)"
                + " at character 1 of \"sped > 1\"");
        assertThat(problem("on && speed")).contains("\"speed\" is a number; compare it", "at character 7 ");
        assertThat(problem("on > 1")).contains("\"on\" is true or false and cannot be compared", "at character 1 ");
        assertThat(problem("speed > on")).contains("\"on\" is not a number", "at character 9 ");
        assertThat(problem("speed >> 1")).contains("expected a parameter at character 8 ");
        assertThat(problem("on hit")).contains("expected && or || or the end at character 4 ");
        assertThat(problem("(on || hit")).contains("expected ) at character 11 ");
        assertThat(problem("on &&")).contains("it ends at character 6 ");
        assertThat(problem("")).contains("it ends at character 1 ");
        assertThat(problem("speed > 1.2.3")).contains("\"1.2.3\" is not a number");
        assertThat(problem("(".repeat(40) + "on" + ")".repeat(40))).contains("too many brackets");
    }
}
