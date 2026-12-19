package dev.ember3d.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.reflect.ClassReflection;
import org.junit.jupiter.api.Test;

/** Lists of strings in component data (F3-087: a prop's piece prefabs). */
class StringListFieldTest {

    public static final class Tagged {
        public String[] tags = new String[0];
    }

    private static FieldSetter tags() throws Exception {
        return FieldSetter.of(ClassReflection.getField(Tagged.class, "tags"));
    }

    @Test
    void aJsonListOfStringsSetsTheArrayAndAnArrayIsCopied() throws Exception {
        FieldSetter field = tags();
        assertThat(field.kind).isEqualTo(FieldSetter.Kind.STRINGS);
        Tagged t = new Tagged();
        field.set(t, new JsonReader().parse("[\"prefab.plank\", \"prefab.chip\"]"));
        assertThat(t.tags).containsExactly("prefab.plank", "prefab.chip");
        String[] given = {"a"};
        field.set(t, given);
        given[0] = "b";
        assertThat(t.tags).containsExactly("a");
    }

    @Test
    void anythingButStringsInTheListIsAnErrorNamingThePlace() throws Exception {
        FieldSetter field = tags();
        assertThatThrownBy(() -> field.set(new Tagged(), new JsonReader().parse("[\"a\", 2]")))
                .hasMessageContaining("[1] must be a string");
        assertThatThrownBy(() -> field.set(new Tagged(), new JsonReader().parse("{ \"a\": 1 }")))
                .hasMessageContaining("a list of strings");
    }

    @Test
    void theSchemaWritesTheKindAndTheDefault() {
        ComponentRegistry registry = new ComponentRegistry();
        registry.register(Tagged.class, Tagged::new);
        JsonValue schema = new JsonReader().parse(ComponentSchema.json(registry));
        String text = schema.toJson(com.badlogic.gdx.utils.JsonWriter.OutputType.json);
        assertThat(text).contains("\"strings\"");
    }
}
