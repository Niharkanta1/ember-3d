package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.render.QualityTier;
import java.util.List;
import org.junit.jupiter.api.Test;

/** An environment's file and its changes in the editor (F3-124). */
class EnvironmentDocumentTest {

    private static final String DAY = """
            { "version": 1, "sun": { "yaw": 40, "pitch": 50 }, "fog": { "color": "#c8d4dc", "start": 20, "end": 120 } }
            """;

    private final EnvironmentDocument day = new EnvironmentDocument("env.day", MapDocumentTest.json(DAY));

    private static JsonValue json(String text) {
        return new JsonReader().parse(text);
    }

    private static List<String> shaders(JsonValue root) {
        return EnvironmentDocument.list(root, "post").stream().map(e -> e.getString("shader")).toList();
    }

    @Test
    void valuesInPartsAreSetAndTakenOut() {
        JsonValue out = EnvironmentDocument.with(day.content(), "fog", "end", new JsonValue(30L));
        assertThat(EnvironmentDocument.value(out, "fog", "end").asInt()).isEqualTo(30);
        assertThat(EnvironmentDocument.value(day.content(), "fog", "end").asInt()).as("the old one").isEqualTo(120);
        out = EnvironmentDocument.with(out, "fog", "low", json("{ \"top\": 1, \"bottom\": 0, \"amount\": 0.5 }"));
        out = EnvironmentDocument.with(out, "fog.low", "amount", new JsonValue(0.75));
        assertThat(EnvironmentDocument.value(out, "fog.low", "amount").asFloat()).isEqualTo(0.75f);
        assertThat(EnvironmentDocument.value(EnvironmentDocument.with(out, "fog", "start", null), "fog", "start"))
                .isNull();
        assertThat(out.getInt("version")).as("what a version 1 can hold stays one").isEqualTo(1);
    }

    @Test
    void effectsAreAddedMovedSwitchedAndMakeItVersion2() {
        JsonValue out = day.content();
        for (String shader : List.of("ember.glow", "shader.lines", "ember.vignette")) {
            out = EnvironmentDocument.withList(out, "post", all -> {
                all.add(json("{ \"shader\": \"" + shader + "\" }"));
                return all;
            });
        }
        assertThat(out.getInt("version")).isEqualTo(2);
        out = EnvironmentDocument.moved(out, "post", 1, -1);
        assertThat(shaders(out)).containsExactly("shader.lines", "ember.glow", "ember.vignette");
        out = EnvironmentDocument.withEntry(out, "post", 1, "intensity", new JsonValue(2L));
        assertThat(EnvironmentDocument.list(out, "post").get(1).getInt("intensity")).isEqualTo(2);
        assertThat(PrefabDocument.same(json(EnvironmentDocument.text(out)), out)).as("written and read").isTrue();
    }

    @Test
    void aStepIsUndone() {
        String before = EnvironmentDocument.text(day.content());
        day.beginStep("Turn the sun");
        day.change(EnvironmentDocument.with(day.content(), "sun", "yaw", new JsonValue(90L)));
        day.endStep();
        assertThat(day.unsaved()).isTrue();
        day.history.undo();
        assertThat(EnvironmentDocument.text(day.content())).isEqualTo(before);
        assertThat(day.unsaved()).isFalse();
    }

    @Test
    void phonesLeaveOutWhatIsForHigh() {
        QualityTier low = QualityTier.LOW_POLY;
        assertThat(EnvironmentEditor.onPhone(json("{ \"shader\": \"a\" }"), low)).isTrue();
        assertThat(EnvironmentEditor.onPhone(json("{ \"from\": \"MEDIUM\" }"), low)).isTrue();
        assertThat(EnvironmentEditor.onPhone(json("{ \"from\": \"HIGH\" }"), low)).isFalse();
        assertThat(EnvironmentEditor.onPhone(json("{ \"enabled\": false }"), low)).isFalse();
        assertThat(EnvironmentEditor.onPhone(json("{ \"from\": \"SEMIREALISTIC\" }"), low)).isFalse();
        assertThat(EnvironmentEditor.onPhone(json("{ \"from\": \"SEMIREALISTIC\" }"), QualityTier.SEMIREALISTIC))
                .isTrue();
    }
}
