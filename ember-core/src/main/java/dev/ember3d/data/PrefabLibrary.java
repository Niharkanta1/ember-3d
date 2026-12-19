package dev.ember3d.data;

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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
 * Rotations are Euler degrees ({@code [yaw, pitch, roll]}). Spawning creates the entity, a {@code Transform} at the
 * given position (prefab values for rotation and scale apply; it does not interpolate from the origin), every prefab
 * component with the prefab's values, then the overrides; then it publishes {@link EntitySpawned} (immediately, so
 * scene-scoped subscribers see it). Not for every frame: per-frame spawners use pools and {@link #reset}.
 */
@PublicApi
public final class PrefabLibrary {

    /** One component of a parsed prefab: its type and the JSON values to apply. */
    private record ComponentData(ComponentRegistry.Type type, JsonValue values) {
    }

    /** A parsed prefab. */
    record Prefab(String id, String file, List<ComponentData> components) {
        boolean has(String component) {
            for (ComponentData c : components) {
                if (c.type().name.equals(component)) {
                    return true;
                }
            }
            return false;
        }
    }

    /** An entity being spawned: its components by name, for overrides. */
    static final class Instance {
        final int entity;
        final Prefab prefab;
        final Map<String, Object> components = new LinkedHashMap<>();
        final Map<String, ComponentRegistry.Type> types = new LinkedHashMap<>();

        Instance(int entity, Prefab prefab) {
            this.entity = entity;
            this.prefab = prefab;
        }
    }

    private static final Log LOG = Log.get("data");

    private final ComponentRegistry registry;
    private final Assets assets;
    private final EventBus events;
    private final Map<String, Prefab> cache = new HashMap<>();
    /** Clean component copies per prefab for {@link #reset}; rebuilt when the prefab object changes (hot reload). */
    private final Map<String, Pristine> pristine = new HashMap<>();

    private record Pristine(Prefab prefab, Object[] components) {
    }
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
     * {@code EntityRef}. An override of a {@code Transform} field does not interpolate either.
     *
     * @throws PrefabException if the prefab or an override is invalid (the entity is not created)
     */
    public int spawn(World world, String prefab, float x, float y, float z, Map<String, Object> overrides) {
        Objects.requireNonNull(overrides, "overrides");
        Instance instance = create(world, prefab(prefab), x, y, z);
        List<String> problems = new ArrayList<>();
        for (Map.Entry<String, Object> e : overrides.entrySet()) {
            override(instance, e.getKey(), e.getValue(), problems, "override \"" + e.getKey() + "\"");
        }
        if (!problems.isEmpty()) {
            world.destroy(instance.entity);
            throw new PrefabException("Cannot spawn prefab \"" + prefab + "\"", problems);
        }
        finish(instance);
        return instance.entity;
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
        Instance instance = create(world, parse(name, name, data), x, y, z);
        finish(instance);
        return instance.entity;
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
        Instance instance = new Instance(entity, null);
        Map<String, Object> added = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();
        for (String key : values.keySet()) {
            int dot = key.indexOf('.');
            if (dot <= 0) {
                problems.add("\"" + key + "\": write Component.field");
                continue;
            }
            String name = key.substring(0, dot);
            if (instance.components.containsKey(name)) {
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
            instance.components.put(name, component);
            instance.types.put(name, type);
        }
        for (Map.Entry<String, Object> e : values.entrySet()) {
            String name = e.getKey().indexOf('.') > 0 ? e.getKey().substring(0, e.getKey().indexOf('.')) : null;
            if (name != null && instance.components.containsKey(name)) {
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
        Pristine clean = pristine.get(prefabId);
        if (clean == null || clean.prefab() != prefab) {
            Object[] made = new Object[prefab.components().size()];
            for (int i = 0; i < made.length; i++) {
                ComponentData data = prefab.components().get(i);
                made[i] = data.type().create();
                apply(data, made[i]);
            }
            clean = new Pristine(prefab, made);
            pristine.put(prefabId, clean);
        }
        for (int c = 0; c < components.size(); c++) {
            Object to = components.get(c);
            if (to == null || to instanceof Transform) {
                continue;
            }
            for (int i = 0; i < clean.components().length; i++) {
                ComponentData data = prefab.components().get(i);
                if (data.type().type != to.getClass()) {
                    continue;
                }
                Object from = clean.components()[i];
                if (data.type().params) {
                    ((dev.ember3d.render.MaterialParams) to).set((dev.ember3d.render.MaterialParams) from);
                    continue;
                }
                for (FieldSetter field : data.type().fields.values()) {
                    Object value = field.get(from);
                    if (value instanceof float[] floats) {
                        value = floats.clone();   // never share an array between the clean copy and a live entity
                    } else if (value instanceof String[] strings) {
                        value = strings.clone();
                    }
                    field.set(to, value);
                }
            }
        }
    }

    // ---- spawning steps ----

    /** Creates the entity with its prefab components and its Transform at (x, y, z). */
    private Instance create(World world, Prefab prefab, float x, float y, float z) {
        int entity = world.create();
        Instance instance = new Instance(entity, prefab);
        boolean hasTransform = false;
        for (ComponentData data : prefab.components()) {
            Object component = data.type().create();
            apply(data, component);
            if (component instanceof Transform t) {
                t.teleport(x, y, z).skipInterpolation();   // prefab rotation and scale, no blend from the origin
                hasTransform = true;
            }
            instance.components.put(data.type().name, component);
            instance.types.put(data.type().name, data.type());
        }
        if (!hasTransform) {
            Transform t = new Transform();
            t.teleport(x, y, z).skipInterpolation();
            instance.components.put("Transform", t);
            instance.types.put("Transform", registry.type("Transform"));
        }
        for (Object component : instance.components.values()) {
            world.add(entity, component);
        }
        return instance;
    }

    /** Sets one override; problems are added with {@code where} in front. Returns true if it was set. */
    private boolean override(Instance instance, String key, Object value, List<String> problems, String where) {
        String component;
        String field;
        int dot = key.indexOf('.');
        if (dot > 0) {
            component = key.substring(0, dot);
            field = key.substring(dot + 1);
            if (!instance.components.containsKey(component)) {
                problems.add(where + ": prefab \"" + instance.prefab.id() + "\" has no component \"" + component
                        + "\" (it has " + instance.components.keySet() + ")");
                return false;
            }
        } else {
            field = key;
            List<String> owners = new ArrayList<>();
            for (Map.Entry<String, ComponentRegistry.Type> e : instance.types.entrySet()) {
                if (e.getValue().fields.containsKey(key)) {
                    owners.add(e.getKey());
                }
            }
            if (owners.isEmpty()) {
                problems.add(where + ": no component of prefab \"" + instance.prefab.id() + "\" has a field \"" + key
                        + "\" (components " + instance.components.keySet() + ")");
                return false;
            }
            if (owners.size() > 1) {
                problems.add(where + ": field \"" + key + "\" is ambiguous; write one of "
                        + owners.stream().map(o -> o + "." + key).toList());
                return false;
            }
            component = owners.get(0);
        }
        ComponentRegistry.Type type = instance.types.get(component);
        if (type.params) {
            try {
                ParamsData.set(instance.components.get(component), field, value);
                return true;
            } catch (IllegalArgumentException e) {
                problems.add(where + ": " + component + "." + field + ": " + e.getMessage());
                return false;
            }
        }
        FieldSetter setter = type.fields.get(field);
        if (setter == null) {
            problems.add(where + ": " + unknownField(type, field));
            return false;
        }
        try {
            setter.set(instance.components.get(component), value);
            if (instance.components.get(component) instanceof Transform t) {
                t.skipInterpolation();   // a moved, turned or scaled spawn must not blend from the prefab's values
            }
            return true;
        } catch (IllegalArgumentException e) {
            problems.add(where + ": " + component + "." + field + ": " + e.getMessage());
            return false;
        }
    }

    /** Last step: publishes {@link EntitySpawned}. */
    private void finish(Instance instance) {
        events.publish(new EntitySpawned(instance.entity, instance.prefab.id()));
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
        Prefab prefab = parse(id, assets.path(id), assets.get(id, JsonValue.class));
        cache.put(id, prefab);
        return prefab;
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
        List<ComponentData> components = new ArrayList<>();
        if (root != null) {
            for (JsonValue field = root.child; field != null; field = field.next) {
                if (!field.name.equals("version") && !field.name.equals("components")) {
                    problems.add(file + ": unknown field \"" + field.name + "\" (expected version, components)");
                }
            }
            JsonValue comps = root.get("components");
            if (comps == null || !comps.isObject()) {
                problems.add(file + ": \"components\" must be an object of component name to field values");
            } else {
                for (JsonValue c = comps.child; c != null; c = c.next) {
                    ComponentData data = component(file, c, problems);
                    if (data != null) {
                        components.add(data);
                    }
                }
            }
        }
        if (!problems.isEmpty()) {
            throw new PrefabException("Invalid prefab \"" + id + "\"", problems);
        }
        return new Prefab(id, file, List.copyOf(components));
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
