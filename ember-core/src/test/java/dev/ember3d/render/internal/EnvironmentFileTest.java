package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.utils.JsonReader;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Reading environment files and the mistakes in them (F3-072), without assets or OpenGL. */
class EnvironmentFileTest {

    static final String DAY = """
            { "version": 1,
              "sky":     { "top": "#3d7cc9", "horizon": "#cfe4f2", "ground": "#6b6157", "sunSize": 2.5, "sunGlow": 0.6 },
              "sun":     { "yaw": 90, "pitch": 30, "color": "#fff1d8", "intensity": 3.2 },
              "ambient": { "sky": "#bcd6f0", "ground": "#8a7a66", "intensity": 0.5 },
              "fog":     { "color": "sky", "start": 25, "end": 90 },
              "grade":   { "exposure": 1.0, "contrast": 1.05, "saturation": 1.1, "tint": "#ffffff" } }
            """;

    private final List<String> problems = new ArrayList<>();

    private EnvironmentFile read(String text) {
        problems.clear();
        return EnvironmentFile.read(new JsonReader().parse(text.replace('\'', '"')), problems);
    }

    private void refused(String parts, String... expected) {
        assertThat(read("{ 'version': 1, " + parts + " }")).as(parts).isNull();
        assertThat(problems).as(parts).containsExactly(expected);
    }

    @Test
    void theFileOfTheSpecIsRead() {
        EnvironmentFile f = read(DAY);

        assertThat(problems).isEmpty();
        assertThat(f.sky.sunSize()).isEqualTo(2.5f);
        assertThat(f.sky.picture()).isNull();
        assertThat(f.sun.intensity()).isEqualTo(3.2f);
        assertThat(f.ambient.intensity()).isEqualTo(0.5f);
        assertThat(f.fog.color()).as("the sky's").isNull();
        assertThat(f.fog.end()).isEqualTo(90f);
        assertThat(f.grade.saturation()).isEqualTo(1.1f);
        assertThat(f.grade.tint()).containsExactly(1f, 1f, 1f);
    }

    @Test
    void coloursAreTurnedIntoLinearOnesAndBack() {
        EnvironmentFile f = read(DAY);

        assertThat(f.sky.top()[0]).isCloseTo((float) Math.pow(0x3d / 255.0, 2.2), within(1e-5f));
        for (int i = 0; i < 256; i++) {
            assertThat(Math.round(EnvironmentFile.screen(EnvironmentFile.linear(i / 255f)) * 255f)).isEqualTo(i);
        }
    }

    @Test
    void theSunStandsAtItsYawAndPitchAndShinesTheOtherWay() {
        float[] d = read(DAY).sun.direction();   // in the +X direction, 30 degrees up

        assertThat(d[0]).isCloseTo(-0.866f, within(1e-3f));
        assertThat(d[1]).isCloseTo(-0.5f, within(1e-3f));
        assertThat(d[2]).isCloseTo(0f, within(1e-3f));
        assertThat(EnvironmentFile.falling(0f, 0f)[2]).as("yaw 0 is +Z").isCloseTo(-1f, within(1e-5f));
    }

    @Test
    void partsMayBeMissingAndValuesHaveDefaults() {
        EnvironmentFile none = read("{ 'version': 1 }");
        assertThat(none.sky).isNull();
        assertThat(none.sun).isNull();
        assertThat(none.ambient).isNull();
        assertThat(none.fog).isNull();
        assertThat(none.grade).isNull();

        EnvironmentFile f = read("{ 'version': 1, 'sky': { 'top': '#000000', 'horizon': '#ffffff' }, "
                + "'sun': { 'yaw': 0, 'pitch': 90 }, 'ambient': { 'sky': '#ff0000' }, "
                + "'fog': { 'start': 1, 'end': 2 } }");
        assertThat(problems).isEmpty();
        assertThat(f.sky.ground()).as("the horizon's").containsExactly(1f, 1f, 1f);
        assertThat(f.sky.sunSize()).isZero();
        assertThat(f.sun.intensity()).isEqualTo(3f);
        assertThat(f.ambient.ground()).as("as from above").containsExactly(1f, 0f, 0f);
        assertThat(f.fog.color()).as("the sky's").isNull();
    }

    @Test
    void aPictureTakesThePlaceOfTheColours() {
        EnvironmentFile f = read("{ 'version': 1, 'sky': { 'picture': 'texture.hills', 'turn': 90 } }");
        assertThat(f.sky.picture()).isEqualTo("texture.hills");
        assertThat(f.sky.turn()).isEqualTo(90f);

        refused("'sky': { 'picture': 'texture.hills', 'top': '#ffffff' }",
                "sky: has both \"picture\" and colours; use one");
        refused("'sky': { 'top': '#ffffff', 'horizon': '#ffffff', 'turn': 3 }",
                "sky: \"turn\" is only used with \"picture\"");
    }

    @Test
    void everyMistakeIsNamedAtOnce() {
        assertThat(read("{ 'version': 3, 'sun': { 'pitch': 100, 'colour': 1 }, 'rainbow': {}, "
                + "'ambient': { 'sky': 'blue', 'intensity': -1 }, 'grade': 5 }")).isNull();
        assertThat(problems).containsExactly(
                "sun: unknown key \"colour\" (known: yaw, pitch, color, intensity)",
                "unknown key \"rainbow\" (known: version, sky, sun, ambient, fog, grade, exposure, toneMap, shadows, "
                        + "litFog, occlusion, moon, stars, clouds, air, wind, post, day)",
                "grade: must be an object ({ ... })",
                "version 3 is not supported (current is 2)",
                "sun: \"yaw\" is required",
                "sun: \"pitch\" must be from -90 to 90 (was 100)",
                "ambient: \"sky\": expected a colour (\"#rrggbb\")",
                "ambient: \"intensity\" must be from 0 to 1000 (was -1)");
        assertThat(read("[]")).isNull();
        assertThat(problems).hasSize(1);
    }

    @Test
    void fogEndsBehindItsStartAndNeedsASkyForTheSkysColour() {
        refused("'fog': { 'color': '#ffffff', 'start': 9, 'end': 9 }",
                "fog: \"end\" (9.0) must be greater than \"start\" (9.0)");
        refused("'fog': { 'color': 'sky', 'start': 1, 'end': 9 }",
                "fog: \"color\" is \"sky\", but the file has no \"sky\"");
        refused("'fog': { 'start': 1, 'end': 9 }", "fog: \"color\" is required");
    }

    @Test
    void lowFogAndShadowsAreRead() {
        EnvironmentFile f = read("{ 'version': 1, 'fog': { 'color': '#ffffff', 'start': 1, 'end': 9, "
                + "'low': { 'top': 1.5, 'bottom': -2, 'amount': 0.8 } }, "
                + "'shadows': { 'softness': 2, 'distance': 35, 'strength': 0.9 } }");
        assertThat(problems).isEmpty();
        assertThat(f.fog.low()).isEqualTo(new EnvironmentFile.Low(1.5f, -2f, 0.8f, null));
        assertThat(f.shadows).isEqualTo(new EnvironmentFile.Shadows(2, 35f, 0.9f));

        refused("'fog': { 'color': '#ffffff', 'start': 1, 'end': 9, 'low': { 'top': 1, 'bottom': 1, 'amount': 2 } }",
                "fog.low: \"bottom\" (1) must be below \"top\" (1)",
                "fog.low: \"amount\" must be from 0 to 1 (was 2)");
        refused("'shadows': { 'softness': 1.5, 'strength': 3 }",
                "shadows: \"softness\" must be 0, 1 or 2 (was 1.5)",
                "shadows: \"strength\" must be from 0 to 1 (was 3)");
    }

    @Test
    void airAndWindAreRead() {
        EnvironmentFile f = read("{ 'version': 1, 'air': [ { 'effect': 'ember.rain', 'amount': 600 }, "
                + "{ 'effect': 'effect.x', 'amount': 5, 'box': [1, 2, 3], 'direction': [1, 0, 0] } ], "
                + "'wind': { 'yaw': 90, 'speed': 5 } }");
        assertThat(problems).isEmpty();
        assertThat(f.air).hasSize(2);
        assertThat(f.air.get(0).box()).containsExactly(16f, 10f, 16f);
        assertThat(f.air.get(0).direction()).containsExactly(0f, -1f, 0f);
        assertThat(f.air.get(1).box()).containsExactly(1f, 2f, 3f);
        assertThat(f.wind.x()).as("yaw 90 blows along X").isEqualTo(5f, org.assertj.core.api.Assertions.within(1e-4f));
        assertThat(f.wind.gusts()).isEqualTo(0.3f);

        refused("'air': [ { 'amount': -1, 'box': [1, 2] }, { 'effect': 'a', 'amount': 1 }, "
                        + "{ 'effect': 'a', 'amount': 1, 'direction': 'down' } ], 'wind': { 'yaw': 0 }",
                "air[0]: \"effect\" is required",
                "air[0]: \"amount\" must be from 0 to 100000 (was -1)",
                "air[0]: \"box\" must be three numbers of 0.1 or more ([x, y, z])",
                "air[2]: \"effect\" names 'a' a second time",
                "air[2]: \"direction\" must be three numbers ([x, y, z])",
                "wind: \"speed\" is required");
    }
}
