package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/** Objects of a map to a prefab and back (F3-105). Everything stays where it is. No ImGui, no GL and no files. */
final class PrefabMaker {

    /**
     * A new prefab and the map that uses it.
     *
     * @param instance the number of the object that stands for the others now
     * @param lost names of objects below the root whose properties for the game a prefab cannot hold
     */
    record Made(JsonValue prefab, MapDocument.State state, int instance, List<String> lost) {
    }

    private PrefabMaker() {
    }

    /**
     * One object that is no prefab becomes the root; for more, or a prefab, the root is empty and they are its children.
     *
     * @param group a new object for that root
     * @param components what an object that is no prefab consists of, by component
     * @throws IllegalArgumentException when one of the objects cannot be in a prefab
     */
    static Made make(MapDocument.State state, Collection<Integer> numbers, String id, int version,
            MapDocument.Item group, Function<MapDocument.Item, JsonValue> components, Predicate<String> isComponent) {
        MapTree tree = new MapTree(state);
        List<MapDocument.Item> top = tree.topmost(numbers);
        if (top.isEmpty()) {
            throw new IllegalArgumentException("Nothing is selected");
        }
        for (int number : tree.withBelow(numbers)) {
            if (tree.item(number).kind().equals(MapDocument.TILES)) {
                throw new IllegalArgumentException(tree.item(number).name()
                        + " is a tile map, which only a map can have");
            }
            if (tree.item(number).kind().equals(MapDocument.TERRAIN)) {
                throw new IllegalArgumentException("The terrain can only be in a map");
            }
            if (tree.item(number).kind().equals(MapDocument.SHAPE)) {
                throw new IllegalArgumentException(tree.item(number).name()
                        + " is a shape, which only a map can have so far");
            }
            if (tree.item(number).kind().equals("spawn")) {
                throw new IllegalArgumentException(tree.item(number).name()
                        + " is a spawn point, which only a map can have");
            }
        }
        MapDocument.Item root = top.get(0);
        MapDocument.State from = state;
        if (top.size() > 1 || root.kind().equals("prefab")) {
            from = top.size() > 1 ? tree.grouped(numbers, group) : alone(state, root, group);
            tree = new MapTree(from);
            root = tree.item(group.number());
        }
        JsonValue prefab = PrefabDocument.empty(version);
        JsonValue own = components.apply(root);
        own.name = "components";
        MapDocument.value(prefab, "components").replace(own);
        List<String> lost = new ArrayList<>();
        JsonValue children = children(tree, root, components, isComponent, lost);
        if (children.child != null) {
            prefab.addChild("children", children);
        }
        JsonValue object = new JsonValue(JsonValue.ValueType.object);
        MapDocument.Item instance = new MapDocument.Item(root.number(), object).with("prefab", new JsonValue(id));
        for (String key : List.of("name", "parent", "attached", "position", "rotation", "scale", "properties")) {
            instance = instance.with(key, MapDocument.value(root.json(), key));
        }
        Set<Integer> gone = tree.withBelow(List.of(root.number()));
        gone.remove(root.number());
        return new Made(prefab, from.withAll(List.of(instance)).without(gone), root.number(), lost);
    }

    /** The state with an object put below a new one that has its pose. */
    private static MapDocument.State alone(MapDocument.State state, MapDocument.Item only, MapDocument.Item group) {
        MapDocument.Item above = group;
        for (String key : List.of("parent", "attached", "position", "rotation", "scale")) {
            above = above.with(key, MapDocument.value(only.json(), key));
        }
        MapDocument.Item inside = only.with("parent", new JsonValue(group.name())).with("attached", null)
                .with("position", null).with("rotation", null).with("scale", null);
        List<MapDocument.Item> all = new ArrayList<>(state.withAll(List.of(inside)).items());
        all.add(state.items().indexOf(only), above);
        return state.withItems(all);
    }

    private static JsonValue children(MapTree tree, MapDocument.Item parent,
            Function<MapDocument.Item, JsonValue> components, Predicate<String> isComponent, List<String> lost) {
        JsonValue out = new JsonValue(JsonValue.ValueType.array);
        List<String> names = new ArrayList<>();
        for (MapDocument.Item item : tree.children(parent.number())) {
            String base = item.name().replaceAll("[/.]+", "-");
            String name = base;
            for (int i = 2; names.contains(name) || isComponent.test(name); i++) {
                name = base + "-" + i;
            }
            names.add(name);
            MapDocument.Item child = new MapDocument.Item(0, new JsonValue(JsonValue.ValueType.object))
                    .with("name", new JsonValue(name));
            for (String key : List.of("position", "rotation", "scale")) {
                child = child.with(key, MapDocument.value(item.json(), key));
            }
            if (item.kind().equals("prefab")) {
                child = child.with("prefab", MapDocument.value(item.json(), "prefab"))
                        .with("set", MapDocument.value(item.json(), "set"));
            } else {
                child = child.with("components", components.apply(item));
            }
            JsonValue below = children(tree, item, components, isComponent, lost);
            if (below.child != null) {
                child = child.with("children", below);
            }
            if (MapDocument.value(item.json(), "properties") != null) {
                lost.add(item.name());
            }
            out.addChild(child.json());
        }
        return out;
    }

    /**
     * The state with an object's prefab taken apart, one level deep: its root is the object itself, its children are
     * objects below it, and a prefab in it is an object of that prefab.
     *
     * @param tree the prefab
     * @param made makes a new object with a free name, given the names used by the others made here
     */
    static MapDocument.State unpacked(MapDocument.State state, int number, PrefabTree tree, Schema schema,
            Function<String, MapDocument.Item> made) {
        MapDocument.Item item = state.item(number);
        JsonValue set = MapDocument.value(item.json(), "set");
        PrefabTree whole = tree.with(set);
        PrefabTree.Node top = whole.node("");
        Transform pose = item.pose(new Transform());
        MapDocument.Item root = loose(item.with("prefab", null).with("set", null), top, schema);
        if (!top.ownTurn.isIdentity() || !top.ownSize.epsilonEquals(1f, 1f, 1f, 0f)) {
            root = root.withPose(pose.position, new Quaternion(pose.rotation).mul(top.ownTurn),
                    new Vector3(pose.scale).scl(top.ownSize));
        }
        List<MapDocument.Item> added = new ArrayList<>();
        Map<String, String> names = new HashMap<>(Map.of("", item.name()));
        for (PrefabTree.Node node : whole.nodes()) {
            if (!node.isOwnChild()) {
                continue;
            }
            MapDocument.Item next = made.apply(node.name());
            names.put(node.path, next.name());
            // A child of the file can be below one that is inside another prefab only by hand; it goes to that object.
            String parent = node.parent;
            while (!names.containsKey(parent)) {
                parent = whole.node(parent).parent;
            }
            next = next.with("parent", new JsonValue(names.get(parent))).with("attached", new JsonValue(true));
            if (node.prefab == null) {
                next = loose(next.withPose(node.position, node.rotation(), node.scale()), node, schema);
            } else {
                next = next.withPose(node.position, node.turn, node.size).with("prefab", new JsonValue(node.prefab))
                        .with("set", inner(MapDocument.value(node.json, "set"), set, node.path));
            }
            added.add(next);
        }
        List<MapDocument.Item> all = new ArrayList<>(state.withAll(List.of(root)).items());
        all.addAll(all.indexOf(root) + 1, added);
        return state.withItems(all);
    }

    /** The object with a node's components as its own. */
    private static MapDocument.Item loose(MapDocument.Item item, PrefabTree.Node node, Schema schema) {
        JsonValue components = PrefabDocument.copy(node.components);
        JsonValue model = MapDocument.value(components, "Model");
        JsonValue asset = model == null ? null : MapDocument.value(model, "asset");
        MapDocument.Item out = item;
        if (asset != null && asset.isString() && !asset.asString().isBlank()) {
            out = out.with("model", PrefabDocument.copy(asset));
            asset.remove();
            if (model.child == null) {
                model.remove();
            }
        }
        return out.with("set", MapDocument.withComponents(null, "", PrefabTree.form(components), false, schema));
    }

    /** A nested prefab's own changes, and over them those of the object that reach into it. */
    private static JsonValue inner(JsonValue own, JsonValue outer, String path) {
        JsonValue out = own == null ? new JsonValue(JsonValue.ValueType.object) : PrefabDocument.copy(own);
        for (JsonValue v = outer == null ? null : outer.child; v != null; v = v.next) {
            String child = PrefabTree.childOf(v.name);
            if (!v.name.startsWith(path + ".Transform.") && (child.equals(path) || child.startsWith(path + "/"))) {
                out = PrefabPanel.with(out, v.name.substring(path.length() + 1), PrefabDocument.copy(v));
            }
        }
        return out.child == null ? null : out;
    }

    /**
     * Moves changes of an object into its prefab.
     *
     * @param prefab the data after it
     * @param set the object's {@code set} after it, or null for none
     */
    record Applied(JsonValue prefab, JsonValue set, int count) {
    }

    /** @param which keys of the object's {@code set}; the place of a child stays with the object */
    static Applied apply(PrefabTree tree, JsonValue set, Predicate<String> which) {
        PrefabTree now = tree;
        JsonValue rest = new JsonValue(JsonValue.ValueType.object);
        int count = 0;
        for (JsonValue v = set == null ? null : set.child; v != null; v = v.next) {
            String path = PrefabTree.childOf(v.name);
            String key = path.isEmpty() ? v.name : v.name.substring(path.length() + 1);
            int dot = key.indexOf('.');
            boolean can = dot > 0 && now.node(path) != null && (path.isEmpty() || !key.startsWith("Transform."));
            if (can && which.test(v.name)) {
                now = now.changed(now.withValue(path, key.substring(0, dot), key.substring(dot + 1), v));
                count++;
            } else {
                rest.addChild(v.name, PrefabDocument.copy(v));
            }
        }
        return new Applied(now.root(), rest.child == null ? null : rest, count);
    }
}
