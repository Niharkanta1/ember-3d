package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.ModelGeometry;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.LevelWord;
import dev.ember3d.data.MeshRef;
import dev.ember3d.devtools.internal.PrefabJson;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * "Fit to model" of a prefab's component (F3-062): what a level word such as {@code body} would give the component for
 * the prefab's model. Learns by trying which component a word makes and which of its fields it sets.
 */
final class FitWords {

    /** A mesh like no real one, so every field a word takes from the mesh differs from the component's default. */
    private static final MeshRef ODD = new MeshRef("?", "?", new BoundingBox(new Vector3(-1.37f, 2.11f, 3.53f),
            new Vector3(6.91f, 14.33f, 22.27f)));
    private static final Vector3 ONE = new Vector3(1f, 1f, 1f);

    /** One word and the fields it may set. */
    private record Word(LevelWord word, Set<String> fields) {
    }

    private final ComponentRegistry registry;
    private final Map<String, Word> byComponent = new LinkedHashMap<>();

    FitWords(ComponentRegistry registry) {
        this.registry = registry;
        for (String key : registry.levelWords()) {
            LevelWord word = registry.levelWord(key);
            Map<String, Set<String>> fields = new LinkedHashMap<>();
            for (String value : word.values()) {
                JsonValue made = make(word, value, ODD, ONE);
                for (JsonValue c = made == null ? null : made.child; c != null; c = c.next) {
                    Set<String> names = fields.computeIfAbsent(c.name, n -> new LinkedHashSet<>());
                    for (JsonValue f = c.child; f != null; f = f.next) {
                        names.add(f.name);
                    }
                }
            }
            fields.forEach((component, names) -> byComponent.putIfAbsent(component, new Word(word, names)));
        }
    }

    /** The values that can fit this component to a model; empty when no word makes it. */
    List<String> values(String component) {
        Word word = byComponent.get(component);
        return word == null ? List.of() : word.word().values();
    }

    /**
     * The fields the component gets.
     *
     * @param scale the prefab's scale
     * @return for each field the word sets its value, null for the default; null when the word refuses the mesh
     */
    Map<String, JsonValue> fit(String component, String value, MeshRef mesh, Vector3 scale) {
        Word word = byComponent.get(component);
        JsonValue made = word == null ? null : make(word.word(), value, mesh, scale);
        JsonValue fields = made == null ? null : MapDocument.value(made, component);
        if (fields == null) {
            return null;
        }
        Map<String, JsonValue> out = new LinkedHashMap<>();
        for (String name : word.fields()) {
            out.put(name, rounded(MapDocument.value(fields, name)));
        }
        return out;
    }

    /** The components a word adds to an empty entity, as prefab JSON; null when it refuses. */
    private JsonValue make(LevelWord word, String value, MeshRef mesh, Vector3 scale) {
        World world = new World(false);
        int entity = world.create();
        world.add(entity, new Transform()).scale.set(scale);
        if (word.apply(world, entity, mesh, value) != null) {
            return null;
        }
        JsonValue components = new JsonReader().parse(PrefabJson.of(world, entity, registry)).get("components");
        components.remove("Transform");
        return components;
    }

    /** Numbers to a tenth of a millimetre: a centre at 3e-9 is meant to be 0. */
    private static JsonValue rounded(JsonValue value) {
        if (value == null) {
            return null;
        }
        if (value.isArray()) {
            JsonValue out = new JsonValue(JsonValue.ValueType.array);
            for (JsonValue v = value.child; v != null; v = v.next) {
                out.addChild(rounded(v));
            }
            return out;
        }
        return value.isDouble() ? new JsonValue(Math.round(value.asDouble() * 1e4) / 1e4) : PrefabDocument.copy(value);
    }

    /**
     * What a prefab's {@code Model} draws.
     *
     * @param node one node of it, or null
     * @throws IllegalArgumentException if it is not loaded or has no such node
     */
    static MeshRef mesh(Assets assets, String model, String node) {
        ModelGeometry geometry = node == null ? ModelGeometry.read(assets, model)
                : ModelGeometry.read(assets, model, node);
        BoundingBox box = new BoundingBox().inf();
        float[] v = geometry.vertices;
        for (int i = 0; i + 2 < v.length; i += 3) {
            box.ext(v[i], v[i + 1], v[i + 2]);
        }
        return new MeshRef(model, node, box.isValid() ? box : null);
    }
}
