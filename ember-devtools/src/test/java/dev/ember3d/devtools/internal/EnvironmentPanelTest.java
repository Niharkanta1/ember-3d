package dev.ember3d.devtools.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.render.EnvironmentValues;
import org.junit.jupiter.api.Test;

/** The environment as a file from the Lighting panel (F3-072). */
class EnvironmentPanelTest {

    private final EnvironmentValues values = new EnvironmentValues();

    private JsonValue json(String file) {
        return new JsonReader().parse(EnvironmentPanel.json(values, file == null ? null : new JsonReader().parse(file)));
    }

    @Test
    void whatIsDrawnBecomesTheFilesKeys() {
        values.skyTop.set((float) Math.pow(0x3d / 255.0, 2.2), 0f, 1f, 1f);
        values.sunDirection.set(0f, -0.5f, -0.8660254f);   // the sun stands towards +Z, 30 degrees up
        values.sunIntensity = 3.2f;
        values.fogColor.set(values.skyHorizon);
        values.fogEnd = 90f;
        values.fogSky = 1f;
        values.fogLowTop = 1.5f;
        values.fogLowBottom = -2f;
        values.fogLowAmount = 0.8f;
        values.shadowStrength = 0.9f;
        values.contrast = 1.05f;

        JsonValue out = json("{ \"sky\": { \"top\": \"#000000\", \"horizon\": \"#000000\" } }");
        assertThat(out.get("sky").getString("top")).isEqualTo("#3d00ff");
        assertThat(out.get("sun").getFloat("yaw")).isEqualTo(0f);
        assertThat(out.get("sun").getFloat("pitch")).isEqualTo(30f);
        assertThat(out.get("fog").getString("color")).isEqualTo("sky");
        assertThat(out.get("fog").getFloat("end")).isEqualTo(90f);
        assertThat(out.get("fog").get("low").getFloat("bottom")).isEqualTo(-2f);
        assertThat(out.get("fog").get("low").has("color")).as("the fog's").isFalse();
        assertThat(out.get("shadows").getFloat("strength")).isEqualTo(0.9f);
        assertThat(out.get("grade").getFloat("contrast")).isEqualTo(1.05f);
    }

    @Test
    void partsThatAreNotDrawnAreLeftOutAndAPictureStays() {
        JsonValue plain = json(null);
        assertThat(plain.has("sky")).isFalse();
        assertThat(plain.has("sun")).isFalse();
        assertThat(plain.has("fog")).isFalse();
        assertThat(plain.has("grade")).isFalse();
        assertThat(plain.has("shadows")).isFalse();
        assertThat(plain.has("ambient")).isTrue();
        assertThat(plain.has("air")).isFalse();
        assertThat(json("{ \"air\": [ { \"effect\": \"ember.rain\", \"amount\": 9 } ] }").get("air").get(0)
                .getString("effect")).isEqualTo("ember.rain");

        JsonValue sky = json("{ \"sky\": { \"picture\": \"texture.hills\", \"turn\": 90 } }").get("sky");
        assertThat(sky.getString("picture")).isEqualTo("texture.hills");
        assertThat(sky.getFloat("turn")).isEqualTo(90f);
        assertThat(sky.has("top")).isFalse();
    }
}
