package dev.ember3d.data;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.FieldHelp;
import org.junit.jupiter.api.Test;

/** Units, ranges and help beside fields (F3-107). */
class FieldHelpTest {

    public static final class Oven {
        @FieldHelp(value = "how hot it gets", unit = "deg C", min = 50f, max = 250f)
        public float heat = 180f;
        @FieldHelp(min = 0f)
        public int trays = 2;
        public boolean on;
    }

    private final ComponentRegistry registry = new ComponentRegistry().register(Oven.class, Oven::new);

    @Test
    void theSchemaHasWhatIsGivenAndNothingElse() {
        JsonValue oven = new JsonReader().parse(ComponentSchema.json(registry)).get("components").get("Oven");
        JsonValue heat = oven.get("heat");
        assertThat(heat.getString("help")).isEqualTo("how hot it gets");
        assertThat(heat.getString("unit")).isEqualTo("deg C");
        assertThat(heat.getFloat("min")).isEqualTo(50f);
        assertThat(heat.getFloat("max")).isEqualTo(250f);
        assertThat(oven.get("trays").getInt("min")).isZero();
        assertThat(oven.get("trays").has("max")).isFalse();
        assertThat(oven.get("trays").has("help")).isFalse();
        assertThat(oven.get("on").size).as("kind and default").isEqualTo(2);
    }

    @Test
    void theRegistryPassesItOn() {
        assertThat(registry.fields("Oven").get(0).help().unit()).isEqualTo("deg C");
        assertThat(registry.fields("Oven").get(2).help()).isNull();
    }
}
