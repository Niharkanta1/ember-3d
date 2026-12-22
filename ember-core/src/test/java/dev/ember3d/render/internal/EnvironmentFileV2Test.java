package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember3d.render.internal.EnvironmentTestSupport.Files;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The list of post effects and the day of an environment file (F3-124). */
class EnvironmentFileV2Test {

    private final Files files = new Files();

    private static List<String> problems(String text) {
        List<String> problems = new ArrayList<>();
        EnvironmentFile read = EnvironmentFile.read(Files.json(text), problems);
        assertThat(read == null).isEqualTo(!problems.isEmpty());
        return problems;
    }

    @Test
    void theFirstVersionIsReadAsItWasAndHasNoEffects() {
        List<String> problems = new ArrayList<>();
        EnvironmentFile day = EnvironmentFile.read(Files.json(EnvironmentFileTest.DAY), problems);

        assertThat(problems).isEmpty();
        assertThat(day.hasPost).isFalse();
        assertThat(day.post).isEmpty();
        assertThat(problems("{ 'version': 1, 'post': [] }")).containsExactly("\"post\" needs \"version\": 2");
        assertThat(problems("{ 'version': 3 }")).containsExactly("version 3 is not supported (current is 2)");
    }

    @Test
    void anEntryHasTheShadersValuesWhereItGivesNone() {
        files.file("env.a", "{ 'version': 2, 'post': [ { 'shader': 'ember.glow', 'intensity': 0.7 }, "
                + "{ 'shader': 'ember.vignette', 'enabled': false }, "
                + "{ 'shader': 'ember.fade', 'color': '#ff0000' } ] }");

        files.stage.show("env.a");

        assertThat(files.effects()).isEqualTo("ember.glow ember.fade");
        assertThat(files.value(0, "intensity")).isEqualTo(0.7f);
        assertThat(files.value(0, "threshold")).isEqualTo(0.75f);
        assertThat(files.value(1, "color")).isEqualTo(1f);
        assertThat(files.stage.entry(1)).as("its place in the file").isEqualTo(2);
    }

    @Test
    void aMistakeNamesTheEntryAndTheRestRuns() {
        files.file("env.a", "{ 'version': 2, 'post': [ { 'shader': 'shader.none' }, 7, "
                + "{ 'shader': 'ember.glow', 'size': 1, 'radius': 'wide', 'from': 'SLOW' }, "
                + "{ 'shader': 'ember.pbr' }, { 'shader': 'ember.fade', 'amount': 0.2 } ] }");

        List<String> problems = files.stage.preview("env.a", files.assets().get("env.a", null));
        files.stage.show("env.a");

        assertThat(problems).hasSize(6);
        assertThat(problems.get(0)).isEqualTo("post[1]: \"shader\" must be the ID of a post effect's shader");
        assertThat(problems.get(1)).isEqualTo("post[2]: \"from\" must be one of LOW, MEDIUM, HIGH, LOW_POLY, "
                + "SEMIREALISTIC");
        assertThat(problems.get(2)).startsWith("post[0]: ").contains("shader.none");
        assertThat(problems.get(3)).isEqualTo("post[2]: 'ember.glow' has no parameter \"size\" (it has: threshold, "
                + "softness, intensity, radius, tint)");
        assertThat(problems.get(4)).startsWith("post[2]: \"radius\": expected a number");
        assertThat(problems.get(5)).startsWith("post[3]: Shader 'ember.pbr' is not a post effect");
        assertThat(files.effects()).isEqualTo("ember.glow ember.fade");
    }

    @Test
    void aPreviewIsDrawnUntilItIsTakenBackAndABadOneChangesNothing() {
        files.file("env.a", "{ 'version': 2, 'fog': { 'color': '#000000', 'start': 5, 'end': 20 } }");
        files.stage.show("env.a");

        files.stage.preview("env.a", Files.json(
                "{ 'version': 2, 'fog': { 'color': '#000000', 'start': 8, 'end': 20 } }"));
        assertThat(files.fogStart()).isEqualTo(8f);
        assertThatThrownBy(() -> files.stage.preview("env.a", Files.json("{ 'version': 2, 'fog': 3 }")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("fog: must be an object");
        files.generation++;   // something else was loaded
        assertThat(files.fogStart()).isEqualTo(8f);

        files.stage.preview("env.a", null);
        assertThat(files.fogStart()).isEqualTo(5f);
    }

    @Test
    void aDayGoesFromOneEnvironmentToTheNextAndRoundAgain() {
        for (int start : new int[] {10, 20}) {
            files.file("env." + start, "{ 'version': 1, 'fog': { 'color': '#000000', 'start': " + start
                    + ", 'end': 90 } }");
        }
        files.file("env.day", "{ 'version': 2, 'day': { 'length': 240, 'start': 6, 'times': [ "
                + "{ 'at': 6, 'environment': 'env.10' }, { 'at': 18, 'environment': 'env.20' } ] } }");
        assertThat(files.stage.hour()).isEqualTo(-1f);

        files.stage.show("env.day");
        assertThat(files.fogStart()).isEqualTo(10f);
        assertThat(files.frame(60f)[EnvironmentStage.FOG_START]).as("a quarter of the day").isEqualTo(15f);
        assertThat(files.stage.hour()).isEqualTo(12f);
        files.stage.setHour(0f);
        assertThat(files.fogStart()).as("from 18 to 6").isEqualTo(15f);

        assertThat(problems("{ 'version': 2, 'day': { 'times': [ { 'at': 6, 'environment': 'a' }, { 'at': 5 } ] } }"))
                .containsExactly("day.times[1]: \"environment\" must be the ID of an environment",
                        "day.times[1]: \"at\" (5) must be later than the one before it");
    }
}
