package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.devtools.internal.editor.EffectFields.Field;
import dev.ember3d.devtools.internal.editor.EffectFields.Module;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Effect files in the editor (F3-122): every field, emitters, and the text that is saved. */
class EffectDocumentTest {

    private final EffectRig rig = new EffectRig();

    /** A value of each kind that is not the standard one. */
    private static List<String> samples(Field f) {
        float some = f.max() > 0f ? f.min() == EffectFields.NONE ? f.max() : f.min() + (f.max() - f.min()) * 0.4f
                : 1.5f;
        return switch (f.kind()) {
            case NUMBER -> List.of(Float.toString(some));
            case WHOLE -> List.of(f.name().equals("frames") ? "3" : Integer.toString(Math.max(1, (int) some)));
            case FLAG -> List.of("true", "false");
            case TEXT -> List.of("\"plane\"", "\"walls\"");
            case VECTOR -> List.of("[1, 2, 3]");
            case WORD -> f.words().stream().map(PrefabFiles::quoted).toList();
            case COLOR -> List.of("\"#ff8000\"", "\"#ff800080\"");
            case ASSET -> List.of("\"" + f.words().get(0) + ".some\"");
            case RANGE -> List.of("2", "[1, 2]");
            case OVER_LIFE -> List.of("2", "[1, 2]", "{ \"value\": [1, 2], \"curve\": [[0, 0], [1, 1]] }");
            case RATE -> List.of("12.5", "{ \"curve\": [[0, 0], [0.5, 30], [1, 0]] }");
            case ALPHA -> List.of("0.5", "{ \"curve\": [[0, 0], [1, 1]] }");
            case WIDTH -> List.of("{ \"curve\": [[0, 0.2], [1, 0]] }");
            case COLORS -> f.path().startsWith("trail.") || EffectFields.TRAIL.contains(f)
                    ? List.of("{ \"gradient\": [[0, \"#ffffff\"], [1, \"#ff000000\"]] }")
                    : List.of("\"#ff8000\"", "[\"#ff8000\", \"#ffffff80\"]",
                    "{ \"gradient\": [[0, \"#ffffff\"], [1, \"#ff000000\"]] }",
                    "{ \"gradient\": [[0, \"#ffffff\"]], \"or\": [[0, \"#ff0000\"], [1, \"#00000000\"]] }");
            case BURSTS -> List.of("[[0, 10], [0.5, 5, 8]]");
            case EMITTER -> List.of("\"other\"");
        };
    }

    private static JsonValue root(JsonValue emitter) {
        JsonValue root = EffectDocument.parse("{ \"version\": 2, \"emitters\": [ { \"name\": \"a\" }, "
                + "{ \"name\": \"other\", \"bursts\": [[0, 1]] } ] }");
        return EffectDocument.withEmitter(root, 0, emitter);
    }

    @Test
    void theGameReadsWhatEveryFieldWrites() {
        List<String> wrong = new ArrayList<>();
        for (Module m : EffectFields.MODULES) {
            for (Field f : m.fields()) {
                for (String sample : samples(f)) {
                    JsonValue e = EffectDocument.parse("{ \"name\": \"a\", \"rate\": 5, \"loop\": true }");
                    e = m.start() == null ? e : m.on(e);
                    e = f.path().equals("draw") || f.path().equals("material")
                            ? EffectDocument.with(e, "model", new JsonValue("model.x")) : e;
                    e = f.path().equals("shape.type") ? EffectDocument.with(e, "shape.model",
                            new JsonValue("model.x")) : e;
                    e = f.path().contains(".decal.") ? EffectDocument.with(e, f.root() + ".decal.texture",
                            new JsonValue("texture.x")) : e;
                    e = f.root().equals("onHit") ? EffectDocument.with(e, "collide.with", new JsonValue("ground")) : e;
                    e = EffectDocument.with(e, f.path(), EffectDocument.parse("[" + sample + "]").child);
                    check(false, root(e), f.path() + " = " + sample, wrong);
                    assertThat(EffectDocument.value(e, f.path())).as(f.path()).isNotNull();
                }
            }
        }
        for (Field f : EffectFields.TRAIL) {
            for (String sample : samples(f)) {
                check(true, EffectDocument.with(EffectDocument.empty(true), f.path(),
                        EffectDocument.parse("[" + sample + "]").child), "trail " + f.path() + " = " + sample, wrong);
            }
        }
        assertThat(wrong).isEmpty();
    }

    private void check(boolean trail, JsonValue content, String what, List<String> wrong) {
        String problem = rig.problem(trail, content);
        if (problem != null) {
            wrong.add(what + ": " + problem);
        }
        String text = EffectDocument.text(content);
        if (!EffectDocument.text(EffectDocument.parse(text)).equals(text)) {
            wrong.add(what + " is not the same after reading: " + text);
        }
        if (rig.problem(trail, EffectDocument.parse(text)) != null && problem == null) {
            wrong.add(what + " cannot be read from " + text);
        }
    }

    @Test
    void everyModuleCanBeSwitchedOnAndOff() {
        JsonValue before = EffectDocument.emitters(EffectDocument.empty(false)).get(0);
        for (Module m : EffectFields.MODULES) {
            if (m.start() == null) {
                continue;
            }
            assertThat(m.isOn(before)).as(m.title()).isFalse();
            JsonValue on = m.on(before);
            assertThat(m.isOn(on)).as(m.title()).isTrue();
            if (!m.title().equals("On hit")) {
                assertThat(rig.problem(false, root(on))).as(m.title()).isNull();
            }
            assertThat(PrefabFiles.inline(m.off(on))).isEqualTo(PrefabFiles.inline(before));
        }
    }

    @Test
    void emittersKeepWhatStartsThem() {
        JsonValue root = root(EffectDocument.parse(
                "{ \"name\": \"a\", \"rate\": 5, \"onDeath\": { \"start\": \"other\" } }"));
        assertThat(EffectDocument.isStarted(root, "other")).isTrue();
        JsonValue renamed = EffectDocument.rename(root, 1, "puff");
        assertThat(EffectDocument.isStarted(renamed, "puff")).isTrue();
        assertThat(rig.problem(false, renamed)).isNull();
        JsonValue copied = EffectDocument.copy(renamed, 1);
        assertThat(names(copied)).containsExactly("a", "puff", "puff-2");
        assertThat(names(EffectDocument.move(copied, 2, 0))).containsExactly("puff-2", "a", "puff");
        JsonValue removed = EffectDocument.remove(renamed, 1);
        assertThat(PrefabFiles.inline(EffectDocument.emitters(removed).get(0))).doesNotContain("onDeath");
        assertThat(names(EffectDocument.add(removed))).containsExactly("a", "particles");
        assertThat(names(root)).as("the old one is as it was").containsExactly("a", "other");
        JsonValue muted = EffectDocument.without(root, Set.of("a"));
        assertThat(EffectDocument.isStarted(muted, "other")).as("goes on starting").isTrue();
        assertThat(rig.problem(false, muted)).isNull();
    }

    private static List<String> names(JsonValue root) {
        List<JsonValue> all = EffectDocument.emitters(root);
        List<String> out = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            out.add(EffectDocument.name(all.get(i), i));
        }
        return out;
    }

    @Test
    void anEffectOfTheFirstVersionGetsEmitters() {
        for (String old : List.of("{ \"version\": 1 }", "{ \"version\": 1, \"texture\": \"texture.x\", \"additive\": "
                + "false, \"count\": 5, \"lifetime\": [1, 2], \"speed\": [0, 1], \"size\": [0.1, 0.4], \"colors\": "
                + "[\"#ff0000\", \"#00ff0000\"], \"fadeIn\": 0.2, \"stretch\": 0.1, \"windShare\": 0.5, \"spin\": "
                + "[-10, 10], \"gravity\": 3, \"floor\": 0 }")) {
            JsonValue whole = EffectDocument.whole(EffectDocument.parse(old));
            assertThat(rig.problem(false, whole)).as(old).isNull();
        }
    }

    @Test
    void aDraggedValueIsOneStep() {
        EffectDocument d = new EffectDocument("effect.a", false, EffectDocument.empty(false));
        String before = d.text().get();
        d.beginStep("Change speed");
        for (int i = 1; i <= 5; i++) {
            float speed = i;
            d.change(EffectDocument.withEmitter(d.stepStart(), 0, EffectDocument.with(
                    EffectDocument.emitters(d.stepStart()).get(0), "speed", EffectDocument.number(speed))));
        }
        d.endStep();
        assertThat(d.text().get()).contains("\"speed\": 5");
        d.history.undo();
        assertThat(d.text().get()).isEqualTo(before);
        assertThat(d.unsaved()).isFalse();
    }
}
