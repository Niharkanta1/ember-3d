package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Who is whose parent in one state of a map, and where everything is (F3-104). An object whose parent is missing, or
 * that is its own over others, counts as one without; the loader reports it. Also the changes of states that need this.
 * No ImGui and no GL.
 */
final class MapTree {

    /** Where dropped objects go, seen from the one they are dropped on. */
    enum Drop {
        BEFORE,
        INTO,
        AFTER
    }

    private final MapDocument.State state;
    private final Map<Integer, MapDocument.Item> byNumber = new HashMap<>();
    private final Map<Integer, MapDocument.Item> parents = new HashMap<>();
    private final Map<Integer, List<MapDocument.Item>> children = new HashMap<>();
    private final List<MapDocument.Item> roots = new ArrayList<>();
    private final Map<Integer, Matrix4> poses = new HashMap<>();

    MapTree(MapDocument.State state) {
        this.state = state;
        Map<String, MapDocument.Item> byName = new HashMap<>();
        for (MapDocument.Item item : state.items()) {
            byNumber.put(item.number(), item);
            byName.put(item.name(), item);
        }
        for (MapDocument.Item item : state.items()) {
            MapDocument.Item parent = item.parent().isEmpty() ? null : byName.get(item.parent());
            if (parent != null) {
                parents.put(item.number(), parent);
            }
        }
        Set<Integer> sound = new HashSet<>();   // reach an object without a parent
        for (MapDocument.Item item : state.items()) {
            Set<Integer> way = new LinkedHashSet<>();
            MapDocument.Item at = item;
            while (at != null && !sound.contains(at.number())) {
                if (!way.add(at.number())) {
                    parents.remove(at.number());   // a circle is cut open here
                    break;
                }
                at = parents.get(at.number());
            }
            sound.addAll(way);
        }
        for (MapDocument.Item item : state.items()) {
            MapDocument.Item parent = parents.get(item.number());
            (parent == null ? roots : children.computeIfAbsent(parent.number(), n -> new ArrayList<>())).add(item);
        }
    }

    MapDocument.State state() {
        return state;
    }

    /** The object with this number, or null. */
    MapDocument.Item item(int number) {
        return byNumber.get(number);
    }

    /** The object above, or null. */
    MapDocument.Item parent(int number) {
        return parents.get(number);
    }

    /** The objects right below, in the file's order. */
    List<MapDocument.Item> children(int number) {
        return children.getOrDefault(number, List.of());
    }

    /** The objects without a parent, in the file's order. */
    List<MapDocument.Item> roots() {
        return roots;
    }

    boolean isBelow(int number, int above) {
        for (MapDocument.Item p = parents.get(number); p != null; p = parents.get(p.number())) {
            if (p.number() == above) {
                return true;
            }
        }
        return false;
    }

    /** Those of the objects that have none of the others above them, in the file's order. */
    List<MapDocument.Item> topmost(Collection<Integer> numbers) {
        Set<Integer> all = new HashSet<>(numbers);
        List<MapDocument.Item> out = new ArrayList<>();
        for (MapDocument.Item item : all.isEmpty() ? List.<MapDocument.Item>of() : state.items()) {
            if (!all.contains(item.number())) {
                continue;
            }
            MapDocument.Item above = parents.get(item.number());
            while (above != null && !all.contains(above.number())) {
                above = parents.get(above.number());
            }
            if (above == null) {
                out.add(item);
            }
        }
        return out;
    }

    /** The objects and everything below them. */
    Set<Integer> withBelow(Collection<Integer> numbers) {
        Set<Integer> out = new LinkedHashSet<>();
        List<Integer> open = new ArrayList<>(numbers);
        while (!open.isEmpty()) {
            int number = open.remove(open.size() - 1);
            if (byNumber.containsKey(number) && out.add(number)) {
                children(number).forEach(child -> open.add(child.number()));
            }
        }
        return out;
    }

    // ---- Where things are ----

    /** The object's place in the map; not to be changed. */
    Matrix4 matrix(MapDocument.Item item) {
        List<MapDocument.Item> way = new ArrayList<>();
        MapDocument.Item at = item;
        while (at != null && !poses.containsKey(at.number())) {
            way.add(at);
            at = parents.get(at.number());
        }
        Matrix4 pose = at == null ? null : poses.get(at.number());
        Transform t = new Transform();
        for (int i = way.size() - 1; i >= 0; i--) {
            way.get(i).pose(t);
            Matrix4 own = new Matrix4(t.position, t.rotation, t.scale);
            pose = pose == null ? own : own.mulLeft(pose);
            poses.put(way.get(i).number(), pose);
        }
        return pose;
    }

    /** Puts the object's pose in the map into a transform. */
    Transform pose(MapDocument.Item item, Transform out) {
        if (parents.get(item.number()) == null) {
            return item.pose(out);   // exactly as written
        }
        HandleMath.decompose(matrix(item), out.position, out.rotation, out.scale);
        return out;
    }

    /** The object with the numbers that put it at a pose in the map, below the parent it has in this tree. */
    MapDocument.Item at(MapDocument.Item item, Vector3 position, Quaternion rotation, Vector3 scale) {
        return below(parents.get(item.number()), item, new Matrix4(position, rotation, scale));
    }

    private MapDocument.Item below(MapDocument.Item parent, MapDocument.Item item, Matrix4 pose) {
        Matrix4 local = parent == null ? pose : new Matrix4(matrix(parent)).inv().mul(pose);
        Vector3 position = new Vector3();
        Quaternion rotation = new Quaternion();
        Vector3 scale = new Vector3();
        HandleMath.decompose(local, position, rotation, scale);
        return item.withPose(position, rotation, scale);
    }

    /** The object as one without a parent, with its pose in the map to the last digit; for showing and copying it. */
    MapDocument.Item alone(MapDocument.Item item) {
        if (item.parent().isEmpty()) {
            return item;
        }
        MapDocument.Item out = item.with("parent", null).with("attached", null);
        if (parents.get(item.number()) == null) {
            return out;
        }
        Transform t = pose(item, new Transform());
        return out.with("position", PrefabPanel.array(t.position.x, t.position.y, t.position.z))
                .with("rotation", PrefabPanel.array(t.rotation.getYaw(), t.rotation.getPitch(), t.rotation.getRoll()))
                .with("scale", PrefabPanel.array(t.scale.x, t.scale.y, t.scale.z));
    }

    // ---- Changes ----

    /**
     * The state with objects below another parent, all where they were. What is below them comes along; the new parent
     * itself and what it is below are left out.
     *
     * @param parent a number, or -1 for none
     */
    MapDocument.State reparented(Collection<Integer> numbers, int parent) {
        MapDocument.Item above = byNumber.get(parent);
        List<MapDocument.Item> changed = new ArrayList<>();
        for (MapDocument.Item item : topmost(movable(numbers, parent))) {
            MapDocument.Item now = parents.get(item.number());
            if (now != above || now == null && !item.parent().isEmpty()) {
                MapDocument.Item out = item.with("parent", above == null ? null : new JsonValue(above.name()));
                if (above == null) {
                    out = out.with("attached", null);
                }
                changed.add(now == above ? out : below(above, out, matrix(item)));
            }
        }
        return changed.isEmpty() ? state : state.withAll(changed);
    }

    private List<Integer> movable(Collection<Integer> numbers, int parent) {
        if (isTiles(parent)) {
            return List.of();
        }
        return numbers.stream().filter(n -> n != parent && !isBelow(parent, n) && !isTiles(n)).toList();
    }

    /** A tile map or the terrain has no parent and is none: the file lists them apart (F3-110, F3-113). */
    private boolean isTiles(int number) {
        MapDocument.Item item = byNumber.get(number);
        return item != null && (item.kind().equals(MapDocument.TILES) || item.kind().equals(MapDocument.TERRAIN));
    }

    /** Each of the objects without its parent, where it was; also where a parent and its child are both among them. */
    MapDocument.State freed(Collection<Integer> numbers) {
        List<MapDocument.Item> changed = new ArrayList<>();
        for (int number : numbers) {
            MapDocument.Item item = byNumber.get(number);
            if (item != null && !item.parent().isEmpty()) {
                MapDocument.Item out = item.with("parent", null).with("attached", null);
                changed.add(parents.get(number) == null ? out : below(null, out, matrix(item)));
            }
        }
        return changed.isEmpty() ? state : state.withAll(changed);
    }

    /** The state with objects dropped on another one in the hierarchy: below it, or beside it in the file's order. */
    MapDocument.State dropped(Collection<Integer> numbers, int target, Drop drop) {
        MapDocument.Item on = byNumber.get(target);
        if (on == null) {   // the empty space under the list
            return ordered(reparented(numbers, -1), numbers(topmost(numbers)), null, true);
        }
        if (drop == Drop.INTO) {
            return reparented(numbers, target);
        }
        MapDocument.Item parent = parents.get(target);
        int above = parent == null ? -1 : parent.number();
        List<Integer> moved = new ArrayList<>(numbers(topmost(movable(numbers, above))));
        moved.remove((Integer) target);
        return moved.isEmpty() ? state : ordered(reparented(moved, above), moved, target, drop == Drop.AFTER);
    }

    private static List<Integer> numbers(List<MapDocument.Item> items) {
        return items.stream().map(MapDocument.Item::number).toList();
    }

    /** With the objects put before or after the target; without one at the start or the end. */
    private static MapDocument.State ordered(MapDocument.State state, Collection<Integer> numbers, Integer target,
            boolean after) {
        Set<Integer> moved = new HashSet<>(numbers);
        List<MapDocument.Item> out = new ArrayList<>();
        List<MapDocument.Item> put = state.items().stream().filter(i -> moved.contains(i.number())).toList();
        for (MapDocument.Item item : state.items()) {
            boolean here = target != null && item.number() == target;
            if (here && !after) {
                out.addAll(put);
            }
            if (!moved.contains(item.number())) {
                out.add(item);
            }
            if (here && after) {
                out.addAll(put);
            }
        }
        if (target == null) {
            out.addAll(after ? out.size() : 0, put);
        }
        return out.equals(state.items()) ? state : state.withItems(out);
    }

    /**
     * The state with the objects in a new group, which is put before the first of them: in their middle, at the height
     * of the lowest, below the parent they share.
     */
    MapDocument.State grouped(Collection<Integer> numbers, MapDocument.Item group) {
        List<MapDocument.Item> items = topmost(numbers);
        if (items.isEmpty()) {
            return state;
        }
        MapDocument.Item shared = parents.get(items.get(0).number());
        Vector3 middle = new Vector3();
        float lowest = Float.MAX_VALUE;
        for (MapDocument.Item item : items) {
            Vector3 p = matrix(item).getTranslation(new Vector3());
            middle.add(p);
            lowest = Math.min(lowest, p.y);
            shared = parents.get(item.number()) == shared ? shared : null;
        }
        middle.scl(1f / items.size()).y = lowest;
        if (shared != null) {
            middle.mul(new Matrix4(matrix(shared)).inv());
        }
        MapDocument.Item made = group.withNumbers("position", middle.x, middle.y, middle.z)
                .with("parent", shared == null ? null : new JsonValue(shared.name()));
        List<MapDocument.Item> all = new ArrayList<>(state.items());
        all.add(all.indexOf(items.get(0)), made);
        return new MapTree(state.withItems(all)).reparented(numbers(items), made.number());
    }

    /** The state with another name for an object, which its children follow. */
    MapDocument.State renamed(int number, String name) {
        List<MapDocument.Item> changed = new ArrayList<>();
        changed.add(byNumber.get(number).with("name", new JsonValue(name)));
        for (MapDocument.Item child : children(number)) {
            changed.add(child.with("parent", new JsonValue(name)));
        }
        return state.withAll(changed);
    }

    /**
     * Objects moved, turned and scaled as the last selected one was (F3-058), round its place.
     *
     * @param from where that one was in the map
     * @param now where it is
     */
    MapDocument.State transformed(Collection<Integer> numbers, Pose from, Transform now) {
        return transformed(numbers, PoseChange.between(from, now, false));
    }

    /**
     * Objects moved, turned and scaled together (F3-107); what is below one of them goes with it. Values that do not
     * change keep their text.
     */
    MapDocument.State transformed(Collection<Integer> numbers, PoseChange change) {
        List<MapDocument.Item> changed = new ArrayList<>();
        Transform pose = new Transform();
        for (MapDocument.Item item : topmost(numbers)) {
            MapDocument.Item parent = parents.get(item.number());
            pose(item, pose);
            boolean placed = change.places(pose.position);
            Vector3 factor = change.own(pose.rotation);
            change.applyTo(pose);
            Vector3 position = pose.position;
            Quaternion rotation = pose.rotation;
            if (parent != null) {   // back to what the file says, relative to the parent
                Matrix4 local = new Matrix4(matrix(parent)).inv().mul(new Matrix4(position, rotation, pose.scale));
                HandleMath.decompose(local, position, rotation, new Vector3());
            }
            MapDocument.Item out = item;
            if (change.turns()) {
                out = out.withNumbers("rotation", rotation.getYaw(), rotation.getPitch(), rotation.getRoll());
            }
            if (placed) {
                out = out.withNumbers("position", position.x, position.y, position.z);
            }
            if (change.scales()) {
                float[] s = item.numbers("scale");
                out = out.withNumbers("scale", s[0] * factor.x, s[1] * factor.y, s[2] * factor.z);
            }
            changed.add(out);
        }
        return changed.isEmpty() ? state : state.withAll(changed);
    }
}
