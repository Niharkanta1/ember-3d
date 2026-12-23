package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * A prefab's data as a tree of the entities it makes (F3-105), those of the prefabs in it included, and the changes of
 * the data that need this. Data with mistakes gives what can be read of it; {@code PrefabLibrary} names the mistakes.
 * No ImGui and no GL; JSON given in is never changed.
 */
final class PrefabTree {

    private static final Set<String> POSE = Set.of("position", "rotation", "scale");

    /** One entity. */
    static final class Node {
        /** The names from the root's child down, or an empty text for the root. */
        String path;
        /** The parent's path; null for the root. */
        String parent;
        /** The prefab a child is made of, or null. */
        String prefab;
        /** Its object in the file; null when it is inside another prefab. */
        JsonValue json;
        /** The child of the file whose {@code set} changes this one; null when the file has its components. */
        String owner;
        /** With {@code owner}: the components without the changes of this file. */
        JsonValue standard;
        /** All components and values, {@code Transform} left out. */
        JsonValue components;
        final Vector3 position = new Vector3();
        final Quaternion turn = new Quaternion();
        final Vector3 size = new Vector3(1f, 1f, 1f);
        /** The turn and scale its components or its prefab have themselves. */
        final Quaternion ownTurn = new Quaternion();
        final Vector3 ownSize = new Vector3(1f, 1f, 1f);

        String name() {
            return path.substring(path.lastIndexOf('/') + 1);
        }

        int depth() {
            return path.isEmpty() ? 0 : 1 + (int) path.chars().filter(c -> c == '/').count();
        }

        boolean isRoot() {
            return path.isEmpty();
        }

        /** Whether this file can move, rename or delete it. */
        boolean isOwnChild() {
            return !isRoot() && json != null;
        }

        Quaternion rotation() {
            return new Quaternion(turn).mul(ownTurn);
        }

        Vector3 scale() {
            return new Vector3(size).scl(ownSize);
        }

        /** The key of a value in its owner's {@code set}, up to the component. */
        private String below() {
            return path.equals(owner) ? "" : path.substring(owner.isEmpty() ? 0 : owner.length() + 1);
        }
    }

    private final JsonValue root;
    private final Function<String, JsonValue> prefabs;
    private final Map<String, Node> nodes = new LinkedHashMap<>();

    /** @param prefabs a prefab's data by its ID; it may throw */
    PrefabTree(JsonValue root, Function<String, JsonValue> prefabs) {
        this.root = root;
        this.prefabs = prefabs;
        read(root, new HashSet<>()).forEach(node -> nodes.put(node.path, node));
    }

    JsonValue root() {
        return root;
    }

    /** Parents before their children, the root first. */
    List<Node> nodes() {
        return List.copyOf(nodes.values());
    }

    /** The model whose bones an entity can hang on (F3-135): of the nearest above it that has one; or null. */
    String hangsOn(String path) {
        Node node = nodes.get(path);
        while (node != null && node.parent != null) {
            node = nodes.get(node.parent);
            JsonValue model = node == null ? null : MapDocument.value(node.components, "Model");
            JsonValue asset = model == null ? null : MapDocument.value(model, "asset");
            if (asset != null && asset.isString()) {
                return asset.asString();
            }
        }
        return null;
    }

    /** The tree of other data, which reads the same prefabs. */
    PrefabTree changed(JsonValue other) {
        return other == root ? this : new PrefabTree(other, prefabs);
    }

    /** The entity with this path, or null. */
    Node node(String path) {
        return nodes.get(path);
    }

    List<Node> children(String path) {
        return nodes.values().stream().filter(n -> path.equals(n.parent)).toList();
    }

    // ---- Reading ----

    private List<Node> read(JsonValue prefab, Set<String> inside) {
        Node top = new Node();
        top.path = "";
        top.json = prefab;
        components(top, prefab);
        List<Node> out = new ArrayList<>();
        out.add(top);
        children(prefab, "", inside, out);
        return out;
    }

    private static void components(Node node, JsonValue owner) {
        node.components = new JsonValue(JsonValue.ValueType.object);
        JsonValue all = MapDocument.value(owner, "components");
        for (JsonValue c = all == null || !all.isObject() ? null : all.child; c != null; c = c.next) {
            if (!c.name.equals("Transform")) {
                node.components.addChild(c.name, PrefabDocument.copy(c));
            } else if (c.isObject()) {
                own(node, "rotation", MapDocument.value(c, "rotation"));
                own(node, "scale", MapDocument.value(c, "scale"));
            }
        }
    }

    private static void own(Node node, String field, JsonValue value) {
        if (value != null) {
            float[] v = numbers(field, value);
            if (field.equals("rotation")) {
                node.ownTurn.setEulerAngles(v[0], v[1], v[2]);
            } else if (field.equals("scale")) {
                node.ownSize.set(v);
            }
        }
    }

    private static float[] numbers(String field, JsonValue value) {
        JsonValue object = new JsonValue(JsonValue.ValueType.object);
        boolean sound = value.isNumber() || value.isArray() && value.size == 3 && value.get(0).isNumber()
                && value.get(1).isNumber() && value.get(2).isNumber();
        if (sound) {
            object.addChild(field, PrefabDocument.copy(value));
        }
        return new MapDocument.Item(0, object).numbers(field);
    }

    private void children(JsonValue owner, String above, Set<String> inside, List<Node> out) {
        JsonValue list = MapDocument.value(owner, "children");
        for (JsonValue c = list == null || !list.isArray() ? null : list.child; c != null; c = c.next) {
            String name = c.isObject() ? new MapDocument.Item(0, c).name() : "";
            String path = above + name;
            if (name.isEmpty() || out.stream().anyMatch(n -> n.path.equals(path))) {
                continue;
            }
            JsonValue prefab = MapDocument.value(c, "prefab");
            List<Node> made;
            if (prefab == null) {
                Node node = new Node();
                components(node, c);
                made = List.of(node);
            } else {
                made = nested(prefab.isString() ? prefab.asString() : "", inside);
                made.get(0).prefab = prefab.asString();
            }
            for (Node node : made) {
                boolean first = node == made.get(0);
                node.path = first ? path : path + "/" + node.path;
                node.parent = first ? above.isEmpty() ? "" : above.substring(0, above.length() - 1)
                        : node.parent.isEmpty() ? path : path + "/" + node.parent;
                node.json = first ? c : null;
                node.owner = prefab == null ? null : path;
                node.standard = prefab == null ? null : PrefabDocument.copy(node.components);
            }
            JsonValue set = MapDocument.value(c, "set");
            for (JsonValue v = set == null || !set.isObject() ? null : set.child; v != null; v = v.next) {
                String child = childOf(v.name);
                String wanted = child.isEmpty() ? path : path + "/" + child;
                JsonValue value = PrefabDocument.copy(v);
                String key = child.isEmpty() ? v.name : v.name.substring(child.length() + 1);
                made.stream().filter(n -> n.path.equals(wanted)).findFirst()
                        .ifPresent(n -> override(n, key, value, child.isEmpty()));
            }
            pose(made.get(0), c);
            out.addAll(made);
            children(c, path + "/", inside, out);
        }
    }

    /** What another prefab makes; one entity without components when it cannot be read or contains itself. */
    private List<Node> nested(String id, Set<String> inside) {
        if (inside.add(id)) {
            try {
                return read(prefabs.apply(id), inside);
            } catch (RuntimeException e) {
                // the library says what is wrong with it
            } finally {
                inside.remove(id);
            }
        }
        Node node = new Node();
        node.path = "";
        node.components = new JsonValue(JsonValue.ValueType.object);
        return new ArrayList<>(List.of(node));
    }

    private static void pose(Node node, JsonValue json) {
        node.position.set(numbers("position", orZero(json, "position")));
        float[] r = numbers("rotation", orZero(json, "rotation"));
        node.turn.setEulerAngles(r[0], r[1], r[2]);
        node.size.set(numbers("scale", orZero(json, "scale")));
    }

    private static JsonValue orZero(JsonValue json, String key) {
        JsonValue v = MapDocument.value(json, key);
        return v == null ? new JsonValue(JsonValue.ValueType.nullValue) : v;
    }

    /** @param top whether the key is of the prefab's root, whose pose is that of the object it is placed by */
    private static void override(Node node, String key, JsonValue value, boolean top) {
        int dot = key.indexOf('.');
        if (dot <= 0) {
            return;
        }
        String component = key.substring(0, dot);
        String field = key.substring(dot + 1);
        if (component.equals("Transform")) {
            if (top) {
                own(node, field, value);
            } else if (field.equals("position")) {
                node.position.set(numbers(field, value));
            } else if (field.equals("rotation")) {
                node.turn.idt();
                own(node, field, value);
            } else if (field.equals("scale")) {
                node.size.set(1f, 1f, 1f);
                own(node, field, value);
            }
            return;
        }
        JsonValue c = MapDocument.value(node.components, component);
        if (c == null) {
            return;
        }
        JsonValue old = MapDocument.value(c, field);
        if (old != null) {
            old.remove();
        }
        c.addChild(field, value);
    }

    /** The same tree with an object's {@code set} over it: what that object of a map is. */
    PrefabTree with(JsonValue set) {
        PrefabTree out = new PrefabTree(root, prefabs);
        for (JsonValue v = set == null || !set.isObject() ? null : set.child; v != null; v = v.next) {
            String path = childOf(v.name);
            Node node = out.nodes.get(path);
            if (node != null) {
                override(node, path.isEmpty() ? v.name : v.name.substring(path.length() + 1), PrefabDocument.copy(v),
                        path.isEmpty());
            }
        }
        return out;
    }

    /** The path in front of an override's key: {@code post/lamp} of {@code post/lamp.Light.range}, or an empty text. */
    static String childOf(String key) {
        int dot = key.indexOf('.');
        if (dot <= 0) {
            return "";
        }
        String first = key.substring(0, dot);
        boolean child = first.indexOf('/') >= 0
                || key.indexOf('.', dot + 1) > dot + 1 && Character.isUpperCase(key.charAt(dot + 1));
        return child ? first : "";
    }

    /** Where the entity is, seen from where the prefab is spawned. */
    Matrix4 matrix(String path) {
        Matrix4 out = new Matrix4();
        for (Node n = nodes.get(path); n != null; n = n.parent == null ? null : nodes.get(n.parent)) {
            out.mulLeft(new Matrix4(n.position, n.rotation(), n.scale()));
        }
        return out;
    }

    // ---- The components of one entity, in the form of a prefab ----

    /** What the Components panel shows of an entity: its components, or with {@code owner} what this file changes. */
    JsonValue view(String path) {
        Node node = nodes.get(path);
        if (node.owner != null) {
            return MapDocument.components(MapDocument.value(nodes.get(node.owner).json, "set"), node.below(),
                    node.standard);
        }
        JsonValue components = MapDocument.value(node.json, "components");
        return form(components == null ? new JsonValue(JsonValue.ValueType.object) : PrefabDocument.copy(components));
    }

    static JsonValue form(JsonValue components) {
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        out.addChild("version", new JsonValue(1L));
        out.addChild("components", components);
        return out;
    }

    /** The prefab with the changed form of {@link #view}. */
    JsonValue withView(String path, JsonValue changed) {
        Node node = nodes.get(path);
        JsonValue components = MapDocument.value(changed, "components");
        if (node.isRoot()) {
            JsonValue out = PrefabDocument.copy(root);
            JsonValue copy = PrefabDocument.copy(components);
            copy.name = "components";
            MapDocument.value(out, "components").replace(copy);
            return out;
        }
        if (node.owner == null) {
            return with(path, item -> item.with("components", components));
        }
        return with(node.owner, item -> item.with("set",
                MapDocument.withComponents(MapDocument.value(item.json(), "set"), node.below(), changed, true, null)));
    }

    /** The prefab with one value of an entity set: in its components, or in the {@code set} that reaches it. */
    JsonValue withValue(String path, String component, String field, JsonValue value) {
        JsonValue view = view(path);
        JsonValue components = MapDocument.value(view, "components");
        JsonValue c = MapDocument.value(components, component);
        JsonValue next = PrefabPanel.with(c == null ? new JsonValue(JsonValue.ValueType.object) : c, field,
                PrefabDocument.copy(value));
        return withView(path, form(PrefabPanel.with(components, component, next)));
    }

    // ---- Changes of the children ----

    /** A name no other child of the parent has. */
    String freeName(String parent, String wanted) {
        String base = wanted.replaceAll("[/.]+", "-").trim();
        base = base.isEmpty() ? "child" : base;
        String name = base;
        for (int i = 2; nodes.containsKey(join(parent, name)); i++) {
            name = base + "-" + i;
        }
        return name;
    }

    static String join(String parent, String name) {
        return parent.isEmpty() ? name : parent + "/" + name;
    }

    /** The prefab with a child added below an entity of the file itself. */
    JsonValue withChild(String parent, JsonValue child) {
        if (parent.isEmpty()) {
            JsonValue out = PrefabDocument.copy(root);
            JsonValue list = MapDocument.value(out, "children");
            if (list == null) {
                list = new JsonValue(JsonValue.ValueType.array);
                out.addChild("children", list);
            }
            list.addChild(PrefabDocument.copy(child));
            return out;
        }
        return with(parent, item -> {
            JsonValue old = MapDocument.value(item.json(), "children");
            JsonValue list = old == null ? new JsonValue(JsonValue.ValueType.array) : PrefabDocument.copy(old);
            list.addChild(PrefabDocument.copy(child));
            return item.with("children", list);
        });
    }

    JsonValue without(String path) {
        JsonValue out = PrefabDocument.copy(root);
        JsonValue child = find(out, path);
        JsonValue list = child.parent;
        child.remove();
        if (list.child == null) {
            list.remove();
        }
        return out;
    }

    JsonValue renamed(String path, String name) {
        return with(path, item -> item.with("name", new JsonValue(name)));
    }

    /** The prefab with a child below another parent, where it was. */
    JsonValue reparented(String path, String parent) {
        Node node = nodes.get(path);
        if (parent.equals(node.parent) || parent.equals(path) || parent.startsWith(path + "/")) {
            return root;
        }
        MapDocument.Item item = new MapDocument.Item(0, node.json)
                .with("name", new JsonValue(freeName(parent, node.name())));
        MapDocument.Item moved = placed(node, item, parent, matrix(path), POSE);
        return changed(without(path)).withChild(parent, moved.json());
    }

    /** The prefab with a child put at a place, seen as {@link #matrix} does; only the named keys are written. */
    JsonValue placed(String path, Matrix4 to, Set<String> keys) {
        Node node = nodes.get(path);
        return with(path, item -> placed(node, item, node.parent, to, keys));
    }

    private MapDocument.Item placed(Node node, MapDocument.Item item, String parent, Matrix4 to, Set<String> keys) {
        Vector3 position = new Vector3();
        Quaternion rotation = new Quaternion();
        Vector3 scale = new Vector3();
        HandleMath.decompose(matrix(parent).inv().mul(to), position, rotation, scale);
        rotation.mul(new Quaternion(node.ownTurn).conjugate());
        scale.set(scale.x / node.ownSize.x, scale.y / node.ownSize.y, scale.z / node.ownSize.z);
        MapDocument.Item out = item;
        if (keys.contains("position")) {
            out = out.withNumbers("position", position.x, position.y, position.z);
        }
        if (keys.contains("rotation")) {
            out = out.withNumbers("rotation", rotation.getYaw(), rotation.getPitch(), rotation.getRoll());
        }
        return keys.contains("scale") ? out.withNumbers("scale", scale.x, scale.y, scale.z) : out;
    }

    /** The prefab with a child of the file changed. */
    JsonValue with(String path, Function<MapDocument.Item, MapDocument.Item> change) {
        JsonValue out = PrefabDocument.copy(root);
        JsonValue old = find(out, path);
        old.replace(change.apply(new MapDocument.Item(0, old)).json());
        return out;
    }

    /** The object of a child in some data of the same shape. */
    private static JsonValue find(JsonValue in, String path) {
        JsonValue at = in;
        for (String name : path.split("/")) {
            JsonValue list = MapDocument.value(at, "children");
            at = null;
            for (JsonValue c = list == null ? null : list.child; c != null && at == null; c = c.next) {
                at = c.isObject() && new MapDocument.Item(0, c).name().equals(name) ? c : null;
            }
            if (at == null) {
                throw new IllegalArgumentException("no child " + path);
            }
        }
        return at;
    }
}
