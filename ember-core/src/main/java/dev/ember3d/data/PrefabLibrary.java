package dev.ember3d.data;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * JSON prefabs (F3-003, ported from Ember2D's F-010), available as {@code context.prefabs()} (F3-004). A prefab is a
 * manifest entry of type {@code prefab} whose ID is the prefab ID; it must be loaded (with its asset group) before use.
 * Its file is parsed, migrated to the current version and validated on first use, then cached.
 *
 * <pre>{@code { "version": 1, "components": {
 *     "Transform": { "rotation": [90, 0, 0], "scale": [2, 2, 2] },
 *     "Health": { "max": 3 } } } }</pre>
 *
 * <p>A prefab may have children (F3-105), each a real child entity with a name, a pose relative to its parent, and
 * either components or another prefab with overrides ({@code set}):
 *
 * <pre>{@code "children": [
 *     { "name": "lamp", "position": [0, 3, 0], "components": { "PointLight": { "range": 8 } } },
 *     { "name": "sign", "position": [0, 2, 0.1], "prefab": "prefab.sign", "set": { "Outline.width": 2 } } ]}</pre>
 *
 * Rotations are Euler degrees ({@code [yaw, pitch, roll]}). Spawning creates the entity, a {@code Transform} at the
 * given position (prefab values for rotation and scale apply; it does not interpolate from the origin), every prefab
 * component with the prefab's values, then the overrides, then its children; then it publishes {@link EntitySpawned} (immediately, so
 * scene-scoped subscribers see it). Not for every frame: per-frame spawners use pools and {@link #reset}.
 */
@PublicApi
public final class PrefabLibrary {

    /** One component of a parsed prefab: its type and the JSON values to apply. */
    private record ComponentData(ComponentRegistry.Type type, JsonValue values) {
    }

    /** One value that is set after the components have those of their prefab. */
    private record Setting(String component, String field, JsonValue value) {
    }

    /**
     * A child, at any depth; the parts of nested prefabs are here too.
     *
     * @param path the names from the root's child down, such as {@code post/lamp}
     * @param parent index of its parent among the parts, or -1 for the root
     * @param components without {@code Transform}, whose final local values are the last three
     */
    record Part(String path, int parent, List<ComponentData> components, List<Setting> settings, Vector3 position,
            Quaternion rotation, Vector3 scale) {
    }

    /** A parsed prefab; {@code parts} has parents before their children. */
    record Prefab(String id, String file, List<ComponentData> components, List<Part> parts,
            Map<String, Integer> index) {
    }

    /** An entity being made: its components by name, for overrides. */
    static final class Instance {
        private final String of;
        private final String child;
        private final String[] names;   // few, so that looking through them is quicker than a map
        private final Object[] components;
        private int size;

        /**
         * @param child its path, or null for the root of the prefab {@code of}
         * @param most how many components it can get
         */
        Instance(String of, String child, int most) {
            this.of = of;
            this.child = child;
            this.names = new String[most];
            this.components = new Object[most];
        }

        /** The last one counts when a file names a component twice. */
        void put(String name, Object component) {
            for (int i = 0; i < size; i++) {
                if (names[i].equals(name)) {
                    components[i] = component;
                    return;
                }
            }
            names[size] = name;
            components[size++] = component;
        }

        /** The component with this name, or null. */
        Object get(String name) {
            for (int i = 0; i < size; i++) {
                if (names[i].equals(name)) {
                    return components[i];
                }
            }
            return null;
        }

        List<String> names() {
            return Arrays.asList(names).subList(0, size);
        }

        /** For messages; put together only when there is one. */
        String who() {
            return child == null ? "prefab \"" + of + "\"" : "child \"" + child + "\" of prefab \"" + of + "\"";
        }

        Object[] all() {
            return size == components.length ? components : Arrays.copyOf(components, size);
        }
    }

    private static final Instance[] NO_PARTS = {};
    private static final List<String> POSE_KEYS = List.of("position", "rotation", "scale");
    private static final List<String> CHILD_KEYS = List.of("name", "position", "rotation", "scale", "components",
            "prefab", "set", "children");

    private static final Log LOG = Log.get("data");

    private final ComponentRegistry registry;
    private final Assets assets;
    private final EventBus events;
    private final Map<String, Prefab> cache = new HashMap<>();
    /** Clean component copies per prefab for {@link #reset}; rebuilt when the prefab object changes (hot reload). */
    private final Map<String, Pristine> pristine = new HashMap<>();

    private record Pristine(Prefab prefab, Clean[] components, Clean[][] parts) {
    }

    /** A component with the prefab's values, and the values: read once, since reading a number makes an object. */
    private static final class Clean {
        final ComponentRegistry.Type type;
        final Object component;
        final FieldSetter[] fields;
        final Object[] values;

        Clean(ComponentRegistry.Type type, Object component) {
            this.type = type;
            this.component = component;
            this.fields = type.params ? new FieldSetter[0] : type.fields.values().toArray(new FieldSetter[0]);
            this.values = new Object[fields.length];
            for (int i = 0; i < fields.length; i++) {
                values[i] = fields[i].get(component);
            }
        }

        void copyTo(Object to) {
            if (type.params) {
                ((dev.ember3d.render.MaterialParams) to).set((dev.ember3d.render.MaterialParams) component);
                return;
            }
            for (int i = 0; i < fields.length; i++) {
                Object value = values[i];
                if (value instanceof float[] floats) {
                    value = floats.clone();   // never share an array between the clean copy and a live entity
                } else if (value instanceof String[] strings) {
                    value = strings.clone();
                }
                fields[i].set(to, value);
            }
        }
    }

    /** The prefabs being parsed, outermost first, to find one that contains itself. */
    private final List<String> parsing = new ArrayList<>();
    private int generation;
    private final Map<Integer, UnaryOperator<JsonValue>> migrations = new HashMap<>();
    private int version = 1;

    public PrefabLibrary(ComponentRegistry registry, Assets assets, EventBus events) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.assets = Objects.requireNonNull(assets, "assets");
        this.events = Objects.requireNonNull(events, "events");
    }

    /**
     * A second library with the same registry and assets, and this one's version and migrations as they are now, which
     * publishes {@link EntitySpawned} to another bus (F3-055). For editors and previews: what they spawn must not reach
     * the game's subscribers.
     */
    public PrefabLibrary withEvents(EventBus events) {
        PrefabLibrary other = new PrefabLibrary(registry, assets, events);
        other.version = version;
        other.migrations.putAll(migrations);
        return other;
    }

    /** The component registry prefabs are built from. */
    public ComponentRegistry registry() {
        return registry;
    }

    /** The version prefab files should have now ({@link #setVersion}). */
    public int version() {
        return version;
    }

    /** Sets the game's prefab data version (default 1); older files are migrated, newer files rejected. */
    public void setVersion(int version) {
        if (version < 1) {
            throw new IllegalArgumentException("version must be >= 1 (was " + version + ")");
        }
        this.version = version;
        cache.clear();
    }

    /** Registers the step from {@code fromVersion} to {@code fromVersion + 1}; it may change and return the JSON. */
    public void addMigration(int fromVersion, UnaryOperator<JsonValue> migration) {
        migrations.put(fromVersion, Objects.requireNonNull(migration, "migration"));
        cache.clear();
    }

    /** True if the manifest lists the prefab. */
    public boolean contains(String prefab) {
        return assets.contains(prefab);
    }

    /**
     * Spawns a prefab with its {@code Transform} at (x, y, z), in metres.
     *
     * @throws PrefabException if the prefab is invalid
     * @throws IllegalArgumentException if the manifest does not list it
     */
    public int spawn(World world, String prefab, float x, float y, float z) {
        return spawn(world, prefab, x, y, z, Map.of());
    }

    /**
     * Spawns a prefab with overrides keyed {@code Component.field} or a bare field name (unique among the prefab's
     * components). Values are Java objects: {@code Integer}, {@code Float}, {@code Boolean}, {@code String}, enum
     * names, {@code Color}, {@code Vector2}, {@code Vector3}, {@code Quaternion}, {@code Rectangle}, {@code float[]},
     * {@code EntityRef}. An override of a {@code Transform} field does not interpolate either. A key with a child's path
     * in front reaches that child: {@code post/lamp.PointLight.range}.
     *
     * @throws PrefabException if the prefab or an override is invalid (the entity is not created)
     */
    public int spawn(World world, String prefab, float x, float y, float z, Map<String, Object> overrides) {
        Objects.requireNonNull(overrides, "overrides");
        return make(world, prefab(prefab), true, x, y, z, overrides);
    }

    /**
     * The entity of a child of a spawned prefab (F3-105), or {@link World#NONE} when it was destroyed since, or when
     * {@code root} is no entity of a prefab with children. During a system, one spawned in that system has none yet.
     * Splits no text, so it may be used every frame.
     *
     * @param path the names from the root's child down: {@code "post/lamp"}
     * @throws IllegalArgumentException if the prefab has no such child
     */
    public int child(World world, int root, String path) {
        Objects.requireNonNull(path, "path");
        PrefabParts parts = world.get(root, PrefabParts.class);
        if (parts == null) {
            return World.NONE;
        }
        Integer i = parts.prefab.index().get(path);
        if (i == null) {
            throw new IllegalArgumentException(parts.prefab.file() + ": " + noChild(parts.prefab, path));
        }
        int entity = parts.entities[i];
        return world.isAlive(entity) ? entity : World.NONE;
    }

    /**
     * How many entities a prefab makes besides the root: its children at every depth (F3-105).
     *
     * @throws PrefabException if the prefab is invalid
     * @throws IllegalArgumentException if the manifest does not list it
     */
    public int prefabChildren(String prefab) {
        return prefab(prefab).parts().size();
    }

    /**
     * A copy of a loaded prefab's data, migrated to the current version, for tools (F3-056). Its components and fields
     * are not checked, so a prefab with mistakes in it can be read and repaired.
     *
     * @throws PrefabException if the file is not an object or cannot be migrated
     * @throws IllegalArgumentException if the manifest does not list it
     */
    public JsonValue data(String prefab) {
        Objects.requireNonNull(prefab, "prefab");
        if (!assets.contains(prefab)) {
            throw unknown(prefab);
        }
        List<String> problems = new ArrayList<>();
        JsonValue root = migrate(copy(assets.get(prefab, JsonValue.class)), assets.path(prefab), problems);
        if (root == null) {
            throw new PrefabException("Invalid prefab \"" + prefab + "\"", problems);
        }
        return root;
    }

    /**
     * Spawns from prefab data that is not an asset, or not yet (F3-056), with the checks and steps of
     * {@link #spawn(World, String, float, float, float)}. The data is parsed each time and not kept.
     *
     * @param name stands for the prefab ID in messages and in {@link EntitySpawned}
     * @throws PrefabException if the data is invalid (no entity is created)
     */
    public int spawnData(World world, String name, JsonValue data, float x, float y, float z) {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(data, "data");
        return make(world, parse(name, name, data), false, x, y, z, Map.of());
    }

    /**
     * Sets component fields on an existing entity from data keyed {@code Component.field} (F3-021, level node
     * properties): a registered component the entity lacks is created and added; values are as for
     * {@link #spawn(World, String, float, float, float, Map) overrides}, or JSON values. Nothing is added when a key
     * is invalid; fields of components the entity already had may have been set by then.
     *
     * @throws PrefabException listing every invalid key (unknown component or field, a value of the wrong type)
     */
    public void set(World world, int entity, Map<String, Object> values) {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(values, "values");
        if (!world.isAlive(entity)) {
            throw new IllegalArgumentException("Entity " + entity + " is not alive");
        }
        Instance instance = new Instance("", null, values.size());
        Map<String, Object> added = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();
        for (String key : values.keySet()) {
            int dot = key.indexOf('.');
            if (dot <= 0) {
                problems.add("\"" + key + "\": write Component.field");
                continue;
            }
            String name = key.substring(0, dot);
            if (instance.get(name) != null) {
                continue;
            }
            ComponentRegistry.Type type = registry.find(name);
            if (type == null) {
                problems.add("\"" + key + "\": unknown component \"" + name + "\"");
                continue;
            }
            Object component = world.get(entity, type.type);
            if (component == null) {
                component = type.create();
                added.put(name, component);
            }
            instance.put(name, component);
        }
        for (Map.Entry<String, Object> e : values.entrySet()) {
            String name = e.getKey().indexOf('.') > 0 ? e.getKey().substring(0, e.getKey().indexOf('.')) : null;
            if (name != null && instance.get(name) != null) {
                override(instance, e.getKey(), e.getValue(), problems, "\"" + e.getKey() + "\"");
            }
        }
        if (!problems.isEmpty()) {
            String who = world.name(entity);
            throw new PrefabException("Cannot set fields on entity " + entity + (who == null ? "" : " ('" + who + "')"),
                    problems);
        }
        for (Object component : added.values()) {
            world.add(entity, component);
        }
    }

    /**
     * Puts component instances back to a prefab's values (pools, {@code kit.common}, I3-080): for each instance
     * whose type is one of the prefab's components, every settable field is copied from a clean copy (a new instance with the prefab's values,
     * made once per prefab). Instances of other types, and {@code Transform}, are left as they are. Works on instances
     * that are not attached to a world (a pool resets them before attaching them again).
     *
     * @throws PrefabException if the prefab is invalid
     * @throws IllegalArgumentException if the manifest does not list it
     */
    public void reset(String prefabId, List<?> components) {
        Prefab prefab = prefab(prefabId);
        Clean[] clean = pristine(prefab).components();
        for (int c = 0; c < components.size(); c++) {
            Object to = components.get(c);
            if (to == null || to instanceof Transform) {
                continue;
            }
            for (int i = 0; i < clean.length; i++) {
                if (clean[i].type.type == to.getClass()) {
                    clean[i].copyTo(to);
                }
            }
        }
    }

    /** Puts a child's components, as {@link #build(Part, String)} made them, back to the prefab's values. */
    void resetPart(Prefab prefab, int part, Object[] components) {
        Clean[] clean = pristine(prefab).parts()[part];
        for (int i = 0; i < clean.length; i++) {
            clean[i].copyTo(components[i]);
        }
        Part p = prefab.parts().get(part);
        Transform t = (Transform) components[clean.length];
        t.position.set(p.position());
        t.rotation.set(p.rotation());
        t.scale.set(p.scale());
        t.skipInterpolation();
    }

    private Pristine pristine(Prefab prefab) {
        Pristine clean = pristine.get(prefab.id());
        if (clean == null || clean.prefab() != prefab) {
            Clean[] made = new Clean[prefab.components().size()];
            for (int i = 0; i < made.length; i++) {
                ComponentData data = prefab.components().get(i);
                Object component = data.type().create();
                apply(data, component);
                made[i] = new Clean(data.type(), component);
            }
            Clean[][] parts = new Clean[prefab.parts().size()][];
            for (int i = 0; i < parts.length; i++) {
                List<ComponentData> data = prefab.parts().get(i).components();
                Object[] components = build(prefab.parts().get(i), prefab.id()).all();
                parts[i] = new Clean[data.size()];   // without the Transform, which is the last
                for (int c = 0; c < data.size(); c++) {
                    parts[i][c] = new Clean(data.get(c).type(), components[c]);
                }
            }
            clean = new Pristine(prefab, made, parts);
            pristine.put(prefab.id(), clean);
        }
        return clean;
    }

    // ---- spawning steps ----

    /** Makes the components of all entities, sets the overrides, and then makes the entities. */
    private int make(World world, Prefab prefab, boolean asset, float x, float y, float z,
            Map<String, Object> overrides) {
        Instance root = build(prefab, x, y, z);
        Instance[] parts = prefab.parts().isEmpty() ? NO_PARTS : buildParts(prefab);
        List<String> problems = new ArrayList<>(0);
        for (Map.Entry<String, Object> e : overrides.entrySet()) {
            override(prefab, root, parts, e.getKey(), e.getValue(), problems);
        }
        childProblems(parts, problems);
        if (!problems.isEmpty()) {
            throw new PrefabException("Cannot spawn prefab \"" + prefab.id() + "\"", problems);
        }
        int entity = world.create();
        for (Object component : root.all()) {
            world.add(entity, component);
        }
        if (parts.length > 0) {
            PrefabParts made = new PrefabParts(this, prefab, asset, components(parts));
            world.add(entity, made);
            made.make(world, entity);
        }
        events.publish(new EntitySpawned(entity, prefab.id()));
        return entity;
    }

    /** The components of the prefab's root, with its Transform at (x, y, z). */
    private Instance build(Prefab prefab, float x, float y, float z) {
        Instance instance = new Instance(prefab.id(), null, prefab.components().size() + 1);
        boolean hasTransform = false;
        for (ComponentData data : prefab.components()) {
            Object component = data.type().create();
            apply(data, component);
            if (component instanceof Transform t) {
                t.teleport(x, y, z).skipInterpolation();   // prefab rotation and scale, no blend from the origin
                hasTransform = true;
            }
            instance.put(data.type().name, component);
        }
        if (!hasTransform) {
            Transform t = new Transform();
            t.teleport(x, y, z).skipInterpolation();
            instance.put("Transform", t);
        }
        return instance;
    }

    /** New components for every child of a prefab. */
    Object[][] partComponents(Prefab prefab) {
        return components(buildParts(prefab));
    }

    private static Object[][] components(Instance[] parts) {
        Object[][] out = new Object[parts.length][];
        for (int i = 0; i < parts.length; i++) {
            out[i] = parts[i].all();
        }
        return out;
    }

    private Instance[] buildParts(Prefab prefab) {
        Instance[] out = new Instance[prefab.parts().size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = build(prefab.parts().get(i), prefab.id());
        }
        return out;
    }

    /** The components of a child; its Transform is the last. */
    private Instance build(Part part, String prefab) {
        Instance instance = new Instance(prefab, part.path(), part.components().size() + 1);
        for (ComponentData data : part.components()) {
            Object component = data.type().create();
            apply(data, component);
            instance.put(data.type().name, component);
        }
        for (Setting s : part.settings()) {
            write(registry.type(s.component()), instance.get(s.component()), s.field(), s.value());
        }
        Transform t = new Transform();
        t.position.set(part.position());
        t.rotation.set(part.rotation());
        t.scale.set(part.scale());
        t.skipInterpolation();
        instance.put("Transform", t);
        return instance;
    }

    private void childProblems(Instance[] parts, List<String> problems) {
        for (Instance part : parts) {
            for (Object component : part.all()) {
                String problem = registry.childProblem(component);
                if (problem != null) {
                    problems.add(part.who() + ": " + problem);
                }
            }
        }
    }

    /** Sets one override of the root or, with a path in front of its key, of a child. */
    private void override(Prefab prefab, Instance root, Instance[] parts, String key, Object value,
            List<String> problems) {
        String where = "override \"" + key + "\"";
        String path = path(key);
        if (path == null) {
            override(root, key, value, problems, where);
            return;
        }
        Integer i = prefab.index().get(path);
        if (i == null) {
            problems.add(where + ": " + noChild(prefab, path));
        } else {
            override(parts[i], key.substring(path.length() + 1), value, problems, where);
        }
    }

    /** The child's path in front of an override's key, or null when the key is one of the root. */
    private String path(String key) {
        int dot = key.indexOf('.');
        if (dot <= 0) {
            return null;
        }
        String first = key.substring(0, dot);
        // Children cannot have a component's name, so this is never both. An unknown component stays the root's
        // problem.
        boolean child = !registry.contains(first) && (first.indexOf('/') >= 0 || key.indexOf('.', dot + 1) > 0
                || !Character.isUpperCase(first.charAt(0)));
        return child ? first : null;
    }

    private static String noChild(Prefab prefab, String path) {
        return "prefab \"" + prefab.id() + "\" has no child \"" + path + "\" (it has " + prefab.index().keySet() + ")";
    }

    /** Sets one override; problems are added with {@code where} in front. Returns what it set, or null. */
    private Setting override(Instance instance, String key, Object value, List<String> problems, String where) {
        String component;
        String field;
        int dot = key.indexOf('.');
        if (dot > 0) {
            component = key.substring(0, dot);
            field = key.substring(dot + 1);
            if (instance.get(component) == null) {
                problems.add(where + ": " + instance.who() + " has no component \"" + component
                        + "\" (it has " + instance.names() + ")");
                return null;
            }
        } else {
            field = key;
            List<String> owners = new ArrayList<>();
            for (String name : instance.names()) {
                if (registry.type(name).fields.containsKey(key)) {
                    owners.add(name);
                }
            }
            if (owners.isEmpty()) {
                problems.add(where + ": no component of " + instance.who() + " has a field \"" + key
                        + "\" (components " + instance.names() + ")");
                return null;
            }
            if (owners.size() > 1) {
                problems.add(where + ": field \"" + key + "\" is ambiguous; write one of "
                        + owners.stream().map(o -> o + "." + key).toList());
                return null;
            }
            component = owners.get(0);
        }
        ComponentRegistry.Type type = registry.type(component);
        if (!type.params && !type.fields.containsKey(field)) {
            problems.add(where + ": " + unknownField(type, field));
            return null;
        }
        try {
            write(type, instance.get(component), field, value);
        } catch (IllegalArgumentException e) {
            problems.add(where + ": " + component + "." + field + ": " + e.getMessage());
            return null;
        }
        return new Setting(component, field, value instanceof JsonValue json ? json : null);
    }

    private static void write(ComponentRegistry.Type type, Object component, String field, Object value) {
        if (type.params) {
            ParamsData.set(component, field, value);
            return;
        }
        type.fields.get(field).set(component, value);
        if (component instanceof Transform t) {
            t.skipInterpolation();   // a moved, turned or scaled spawn must not blend from the prefab's values
        }
    }

    // ---- parsing ----

    /**
     * Hot reload (Ember2D F-008): assets changed, so every cached prefab is parsed again from its current JSON;
     * later spawns use it. One that is now invalid keeps its old version and the problems are logged.
     */
    private void refresh() {
        generation = assets.generation();
        Map<String, Prefab> old = new HashMap<>(cache);
        cache.clear();
        for (Map.Entry<String, Prefab> e : old.entrySet()) {
            try {
                prefab(e.getKey());
            } catch (PrefabException ex) {
                LOG.error("Hot reload of prefab \"" + e.getKey() + "\" failed; keeping the old version: "
                        + ex.problems());
                cache.put(e.getKey(), e.getValue());
            } catch (RuntimeException ex) {
                LOG.error("Hot reload of prefab \"" + e.getKey() + "\" failed; keeping the old version: "
                        + ex.getMessage());
                cache.put(e.getKey(), e.getValue());
            }
        }
    }

    Prefab prefab(String id) {
        if (assets.generation() != generation) {
            refresh();
        }
        Prefab cached = cache.get(id);
        if (cached != null) {
            return cached;
        }
        if (!assets.contains(id)) {
            throw unknown(id);
        }
        parsing.add(id);
        try {
            Prefab prefab = parse(id, assets.path(id), assets.get(id, JsonValue.class));
            cache.put(id, prefab);
            return prefab;
        } finally {
            parsing.remove(parsing.size() - 1);
        }
    }

    private static IllegalArgumentException unknown(String id) {
        return new IllegalArgumentException("Unknown prefab \"" + id + "\": not in the asset manifest");
    }

    /** A copy, because migrations may edit it. */
    private static JsonValue copy(JsonValue data) {
        return new JsonReader().parse(data.toJson(JsonWriter.OutputType.json));
    }

    private Prefab parse(String id, String file, JsonValue source) {
        List<String> problems = new ArrayList<>();
        JsonValue root = migrate(copy(source), file, problems);
        List<ComponentData> components = List.of();
        List<Part> parts = new ArrayList<>();
        if (root != null) {
            for (JsonValue field = root.child; field != null; field = field.next) {
                if (!field.name.equals("version") && !field.name.equals("components")
                        && !field.name.equals("children")) {
                    problems.add(file + ": unknown field \"" + field.name
                            + "\" (expected version, components, children)");
                }
            }
            components = components(file, root, problems);
            children(file, root, "", -1, parts, problems);
        }
        Map<String, Integer> index = new LinkedHashMap<>();
        for (int i = 0; i < parts.size(); i++) {
            index.put(parts.get(i).path(), i);
        }
        Prefab prefab = new Prefab(id, file, List.copyOf(components), List.copyOf(parts), index);
        if (problems.isEmpty() && !parts.isEmpty()) {
            childProblems(buildParts(prefab), problems);
        }
        if (!problems.isEmpty()) {
            throw new PrefabException("Invalid prefab \"" + id + "\"", problems);
        }
        return prefab;
    }

    private List<ComponentData> components(String where, JsonValue owner, List<String> problems) {
        List<ComponentData> out = new ArrayList<>();
        JsonValue comps = owner.get("components");
        if (comps == null || !comps.isObject()) {
            problems.add(where + ": \"components\" must be an object of component name to field values");
            return out;
        }
        for (JsonValue c = comps.child; c != null; c = c.next) {
            ComponentData data = component(where, c, problems);
            if (data != null) {
                out.add(data);
            }
        }
        return out;
    }

    /** Reads the {@code children} of a prefab or of a child, each before its own children. */
    private void children(String file, JsonValue owner, String above, int parent, List<Part> out,
            List<String> problems) {
        JsonValue list = owner.get("children");
        if (list == null) {
            return;
        }
        if (!list.isArray()) {
            problems.add(file + ": \"children\" must be a list ([ ... ])");
            return;
        }
        Set<String> names = new HashSet<>();
        for (Part part : out) {
            if (part.parent() == parent) {   // those of a nested prefab
                names.add(part.path().substring(above.length()));
            }
        }
        int number = 0;
        for (JsonValue child = list.child; child != null; child = child.next, number++) {
            String name = child.isObject() && child.has("name") && child.get("name").isString()
                    ? child.getString("name") : null;
            if (name == null) {
                problems.add(file + ": children[" + number + "] of " + (above.isEmpty() ? "the root" : "\""
                        + above.substring(0, above.length() - 1) + "\"") + " needs a \"name\"");
                continue;
            }
            String path = above + name;
            String where = file + ", child \"" + path + "\"";
            if (name.isBlank() || name.indexOf('/') >= 0 || name.indexOf('.') >= 0) {
                problems.add(where + ": a name must not be empty or have a / or a dot");
            } else if (registry.contains(name)) {
                problems.add(where + ": this is the name of a component");
            } else if (!names.add(name)) {
                problems.add(where + ": another child has the same name");
            } else {
                child(file, where, child, path, parent, out, problems);
            }
        }
    }

    private void child(String file, String where, JsonValue child, String path, int parent, List<Part> out,
            List<String> problems) {
        int before = problems.size();
        for (JsonValue field = child.child; field != null; field = field.next) {
            if (!CHILD_KEYS.contains(field.name)) {
                problems.add(where + ": unknown field \"" + field.name + "\" (expected "
                        + String.join(", ", CHILD_KEYS) + ")");
            }
        }
        boolean nested = child.has("prefab");
        if (nested && child.has("components")) {
            problems.add(where + ": has both \"prefab\" and \"components\"; change a prefab's values with \"set\"");
        } else if (!nested && child.has("set")) {
            problems.add(where + ": \"set\" needs a \"prefab\"; write the values in \"components\"");
        }
        Transform pose = new Transform();
        for (String key : POSE_KEYS) {
            JsonValue v = child.get(key);
            try {
                if (v != null && key.equals("scale") && v.isNumber()) {
                    pose.scale.set(v.asFloat(), v.asFloat(), v.asFloat());
                } else if (v != null) {
                    registry.type("Transform").fields.get(key).set(pose, v);
                }
            } catch (IllegalArgumentException e) {
                problems.add(where + ": " + key + ": " + e.getMessage());
            }
        }
        Prefab from;
        if (nested) {
            from = nested(where, child.get("prefab"), problems);
        } else {
            from = new Prefab(path, file, child.has("components") ? components(where, child, problems) : List.of(),
                    List.of(), Map.of());
        }
        if (from == null || problems.size() > before) {
            return;
        }
        int first = out.size();
        flatten(where, from, child.get("set"), pose, path, parent, out, problems);
        if (problems.size() == before) {
            children(file, child, path + "/", first, out, problems);
        }
    }

    /** The prefab a child is made of, or null with a problem. */
    private Prefab nested(String where, JsonValue value, List<String> problems) {
        String id = value.isString() ? value.asString() : null;
        if (id == null) {
            problems.add(where + ": \"prefab\" must be the ID of a prefab");
        } else if (parsing.contains(id)) {
            problems.add(where + ": prefab \"" + id + "\" contains itself (" + String.join(" > ", parsing) + " > " + id
                    + ")");
        } else {
            try {
                return prefab(id);
            } catch (PrefabException e) {
                e.problems().forEach(p -> problems.add(where + ": " + p));
            } catch (RuntimeException e) {   // unknown, or not loaded
                problems.add(where + ": " + e.getMessage());
            }
        }
        return null;
    }

    /** Adds the entities of {@code from} as a child and the children below it, with what {@code set} changes. */
    private void flatten(String where, Prefab from, JsonValue set, Transform pose, String path, int parent,
            List<Part> out, List<String> problems) {
        Instance root = build(from, 0f, 0f, 0f);
        Instance[] parts = buildParts(from);
        List<List<Setting>> settings = new ArrayList<>();
        settings.add(new ArrayList<>());
        for (Part part : from.parts()) {
            settings.add(new ArrayList<>(part.settings()));
        }
        if (set != null && !set.isObject()) {
            problems.add(where + ": \"set\" must be an object ({ ... })");
            return;
        }
        for (JsonValue v = set == null ? null : set.child; v != null; v = v.next) {
            String below = path(v.name);
            Integer i = below == null ? Integer.valueOf(-1) : from.index().get(below);
            String at = where + ": \"" + v.name + "\"";
            if (i == null) {
                problems.add(at + ": " + noChild(from, below));
                continue;
            }
            if (v.name.indexOf('.', below == null ? 0 : below.length() + 1) < 0) {
                problems.add(at + ": write Component.field");   // code may shorten a key, data may not
                continue;
            }
            Setting done = override(i < 0 ? root : parts[i], i < 0 ? v.name : v.name.substring(below.length() + 1), v,
                    problems, at);
            if (done != null && !done.component().equals("Transform")) {
                settings.get(i + 1).add(done);
            }
        }
        // The child's turn, then the prefab's own, as for an object of a map; the pose is where it is.
        Transform own = (Transform) root.get("Transform");
        int first = out.size();
        out.add(new Part(path, parent, withoutTransform(from.components()), List.copyOf(settings.get(0)),
                new Vector3(pose.position), new Quaternion(pose.rotation).mul(own.rotation),
                new Vector3(pose.scale).scl(own.scale)));
        for (int i = 0; i < parts.length; i++) {
            Part part = from.parts().get(i);
            Transform t = (Transform) parts[i].get("Transform");
            out.add(new Part(path + "/" + part.path(), first + 1 + part.parent(), part.components(),
                    List.copyOf(settings.get(i + 1)), new Vector3(t.position), new Quaternion(t.rotation),
                    new Vector3(t.scale)));
        }
    }

    private static List<ComponentData> withoutTransform(List<ComponentData> components) {
        return components.stream().filter(c -> c.type().type != Transform.class).toList();
    }

    private JsonValue migrate(JsonValue root, String file, List<String> problems) {
        if (!root.isObject()) {
            problems.add(file + ": must be a JSON object");
            return null;
        }
        JsonValue v = root.get("version");
        if (v == null || !v.isLong()) {
            problems.add(file + ": \"version\" is required (a whole number; current is " + version + ")");
            return null;
        }
        int fileVersion = v.asInt();
        if (fileVersion > version) {
            problems.add(file + ": version " + fileVersion + " is newer than the game's prefab version " + version);
            return null;
        }
        while (fileVersion < version) {
            UnaryOperator<JsonValue> step = migrations.get(fileVersion);
            if (step == null) {
                problems.add(file + ": no migration from version " + fileVersion + " to " + (fileVersion + 1));
                return null;
            }
            root = step.apply(root);
            fileVersion++;
            JsonValue vv = root.get("version");
            if (vv != null) {
                vv.set(fileVersion, null);
            } else {
                root.addChild("version", new JsonValue(fileVersion));
            }
        }
        return root;
    }

    private ComponentData component(String file, JsonValue c, List<String> problems) {
        ComponentRegistry.Type type = registry.find(c.name);
        if (type == null) {
            problems.add(file + ": unknown component \"" + c.name + "\" (registered: " + registry.names() + ")");
            return null;
        }
        if (!c.isObject()) {
            problems.add(file + ": " + c.name + ": must be an object of field values");
            return null;
        }
        Object probe = type.create();
        int before = problems.size();
        for (JsonValue f = c.child; f != null; f = f.next) {
            if (type.params) {
                try {
                    ParamsData.set(probe, f.name, f);
                } catch (IllegalArgumentException e) {
                    problems.add(file + ": " + c.name + "." + f.name + ": " + e.getMessage());
                }
                continue;
            }
            FieldSetter setter = type.fields.get(f.name);
            if (setter == null) {
                problems.add(file + ": " + c.name + ": " + unknownField(type, f.name));
                continue;
            }
            try {
                setter.set(probe, f);
            } catch (IllegalArgumentException e) {
                problems.add(file + ": " + c.name + "." + f.name + ": " + e.getMessage());
            }
        }
        return problems.size() == before ? new ComponentData(type, c) : null;
    }

    private static void apply(ComponentData data, Object component) {
        if (data.type().params) {
            ParamsData.setAll(component, data.values());
            return;
        }
        for (JsonValue f = data.values().child; f != null; f = f.next) {
            data.type().fields.get(f.name).set(component, f);
        }
    }

    private static String unknownField(ComponentRegistry.Type type, String field) {
        String unsupported = type.unsupported.get(field);
        if (unsupported != null) {
            return "field \"" + field + "\" of " + type.name + " has type " + unsupported
                    + ", which cannot be set from data";
        }
        return "unknown field \"" + field + "\" of " + type.name + " (fields: " + type.fields.keySet() + ")";
    }
}
