package dev.ember3d.animation.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.animation.AnimationEvent;
import dev.ember3d.assets.internal.ClipSet;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The clip file of a model (F3-068, criterion 7). */
class ClipFileTest {

    private final ClipSet set = ClipSet.of(Dummy.model());

    private List<String> problems(String json) {
        List<String> problems = new ArrayList<>();
        ClipFile.read(new JsonReader().parse(json), set, problems);
        return problems;
    }

    @Test
    void whatIsWrongIsReportedAllAtOnce() {
        List<String> problems = problems("""
                { "version": 2, "model": "model.dummy", "rot": "x", "root": "tail",
                  "masks": { "upper": { "from": ["spine", "wing"] }, "upper": { "from": ["head"] }, "none": {} },
                  "clips": {
                    "Flying": { "rootMotion": true },
                    "Throw": { "rootMotion": "yes", "event": [], "events": [
                        { "at": 99, "name": "late" }, { "at": -0.1, "name": "early" }, { "name": "when" } ] } } }""");
        assertThat(problems).hasSize(12);
        assertThat(String.join("\n", problems)).contains("unknown key \"rot\"", "\"version\" must be 1",
                "no bone 'tail'", "no bone 'wing'", "masks.upper: there are two masks", "masks.none: \"from\" must be",
                "clips.Flying: the model has no clip", "\"rootMotion\" must be", "unknown key \"event\"",
                "99.0 s is outside the clip", "-0.1 s is outside", "clips.Throw.events[2]: must be {");
    }

    @Test
    void theRestOfAFileWithProblemsIsUsed() {
        List<String> problems = new ArrayList<>();
        ClipFile file = ClipFile.read(new JsonReader().parse("""
                { "version": 1, "model": "m", "masks": { "arms": { "from": ["upperarm.l", "upperarm.r"] } },
                  "clips": { "Nope": {}, "Throw": { "events": [ { "at": 0.5, "name": "b" }, { "at": 0.2, "name": "a" } ] } } }"""),
                set, problems);
        assertThat(problems).hasSize(1);
        assertThat(file.info(set.clip("Throw")).names).containsExactly("a", "b");
        float[] arms = file.mask("arms");
        assertThat(arms[set.node("hand.l")]).isEqualTo(1f);
        assertThat(arms[set.node("hand.r")]).isEqualTo(1f);
        assertThat(arms[set.node("spine")]).isZero();
        assertThat(file.mask("head")[set.node("head")]).isEqualTo(1f);
        assertThat(file.mask("tail")).isNull();
        assertThat(file.root(null).node).as("the topmost bone of the skin").isEqualTo(set.node("root"));
    }

    @Test
    void aChangedFileWorksAtOnce() {
        Stage s = new Stage("\"clips\": { \"Running_A\": { \"events\": [ { \"at\": 0.2, \"name\": \"old\" } ] } }",
                "Running_A");
        s.frame(0.3f);
        s.file = Stage.read("\"clips\": { \"Running_A\": { \"events\": [ { \"at\": 0.4, \"name\": \"new\" } ] } }");
        s.generation++;
        s.frame(0.2f);
        assertThat(s.events).containsExactly(new AnimationEvent(s.hero, "Running_A", "old"),
                new AnimationEvent(s.hero, "Running_A", "new"));
    }
}
