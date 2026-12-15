package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember3d.assets.Assets;
import dev.ember3d.collision.Collider;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;

/** The open prefab as JSON, its edits and the schema (F3-056). */
class PrefabDocumentTest {

    private static final String BARREL = "{\"version\": 1, \"components\": {"
            + "\"Model\": {\"asset\": \"model.barrel\", \"visible\": true},"
            + "\"Collider\": {\"radius\": 0.45, \"points\": [0, 1, 2]},"
            + "\"MaterialParams\": {\"u_glow\": 2}}}";

    private final ComponentRegistry registry = new ComponentRegistry();
    private final Schema schema = new Schema(registry);
    private final PrefabDocument document = new PrefabDocument("prefab.barrel", json(BARREL), schema);
    private final EditHistory history = new EditHistory(200);

    private static JsonValue json(String text) {
        return new JsonReader().parse(text);
    }

    private static JsonValue value(String text) {
        return json("[" + text + "]").child;
    }

    private String text() {
        return document.json().toJson(JsonWriter.OutputType.json);
    }

    @Test
    void theSchemaHasKindsDefaultsAndEnumNames() {
        Schema.Component collider = schema.component("Collider");
        assertThat(collider.field("radius").kind()).isEqualTo("float");
        assertThat(collider.field("radius").standard().asFloat()).isEqualTo(0.5f);
        assertThat(collider.field("shape").values()).contains("CIRCLE", "BOX");
        assertThat(collider.field("nope")).isNull();
        assertThat(schema.component("MaterialParams").params()).isTrue();
        assertThat(schema.component("Nope")).isNull();
        assertThat(schema.names()).containsExactlyElementsOf(registry.names());
    }

    @Test
    void settingTheDefaultRemovesTheKeyAndOthersStay() {
        history.run(document.set("Collider", "radius", new JsonValue(0.8f)));
        assertThat(document.value("Collider", "radius").asFloat()).isEqualTo(0.8f);
        history.run(document.set("Collider", "radius", new JsonValue(0.5f)));
        assertThat(document.value("Collider", "radius")).isNull();
        assertThat(document.value("Collider", "points").size).isEqualTo(3);
        assertThat(document.value("Model", "visible").asBoolean()).as("written default stays until touched").isTrue();
        history.run(document.reset("Model", "visible"));
        assertThat(document.value("Model", "visible")).isNull();
        history.run(document.set("Outline", "color", value("\"#FF0000FF\"")));
        assertThat(document.value("Outline", "color").asString()).as("adds the component").isEqualTo("#FF0000FF");
    }

    @Test
    void aChangedKeyKeepsItsPlace() {
        history.run(document.set("Model", "asset", new JsonValue("model.crate")));
        assertThat(document.components().get("Model").child.name).isEqualTo("asset");
        assertThat(document.components().child.name).isEqualTo("Model");
    }

    @Test
    void everyChangeIsUndoneExactly() {
        String first = text();
        history.run(document.set("Collider", "radius", new JsonValue(0.8f)));
        history.run(document.add("Mover"));
        history.run(document.remove("Model"));
        history.run(document.reset("Collider", "points"));
        history.run(document.set("MaterialParams", "u_Glow", new JsonValue(3)));
        String last = text();
        assertThat(document.value("MaterialParams", "u_glow").asInt()).as("names differ by case").isEqualTo(2);
        while (history.undo()) {
            // all of it
        }
        assertThat(text()).isEqualTo(first);
        assertThat(history.unsaved()).isFalse();
        while (history.redo()) {
            // all of it
        }
        assertThat(text()).isEqualTo(last);
    }

    @Test
    void everyFieldOfEveryComponentCanBeSetToItsDefaultAndBack() {
        for (String name : schema.names()) {
            for (Schema.Field field : schema.component(name).fields()) {
                if (field.standard().isNull()) {
                    continue;
                }
                JsonValue with = document.withValue(document.json(), name, field.name(), field.standard());
                assertThat(with.get("components").get(name).has(field.name())).as(name + "." + field.name()).isFalse();
            }
        }
    }

    @Test
    void theWorkedExampleOfTheSpec() {
        World world = new World(false);
        Assets none = (Assets) Proxy.newProxyInstance(Assets.class.getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> {
                    throw new UnsupportedOperationException(method.getName());
                });
        PrefabLibrary prefabs = new PrefabLibrary(registry, none, new QuietEvents());

        history.run(document.set("Collider", "radius", new JsonValue(0.8f)));
        int preview = prefabs.spawnData(world, document.id(), document.json(), 0f, 0f, 0f);

        assertThat(world.get(preview, Collider.class).radius).isEqualTo(0.8f);
        history.undo();
        assertThat(history.unsaved()).isFalse();
    }
}
