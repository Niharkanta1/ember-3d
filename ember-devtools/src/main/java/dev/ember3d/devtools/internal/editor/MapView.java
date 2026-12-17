package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelException;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Keeps the editor's world equal to the open map (F3-058). Entities come from the game's own {@link LevelLoader}. Only
 * objects whose JSON changed are made again, and those that only moved or turned are not.
 */
final class MapView {

    private static final class Shown {
        JsonValue json;
        int entity;
        boolean broken;
        /** The turn the entity has beyond the object's: the prefab's own. */
        final Quaternion own = new Quaternion();
    }

    private final World world;
    private final LevelLoader loader;
    private final MapDocument document;
    private final Map<Integer, Shown> shown = new HashMap<>();
    private final Transform pose = new Transform();
    private String base;
    private boolean baseShown;
    private Level baseLevel;
    private final Set<String> baseNames = new HashSet<>();
    private JsonValue baseRoom;

    /** @param loader its strictness is changed as needed */
    MapView(World world, LevelLoader loader, MapDocument document) {
        this.world = world;
        this.loader = loader;
        this.document = document;
    }

    /** Makes, changes and removes entities until the world shows the state. */
    void follow(MapDocument.State state) {
        if (!baseShown || !Objects.equals(base, state.base())) {
            showBase(state.base());
        }
        Set<Integer> gone = new HashSet<>(shown.keySet());
        for (MapDocument.Item item : state.items()) {
            gone.remove(item.number());
            Shown s = shown.computeIfAbsent(item.number(), n -> new Shown());
            if (s.json == item.json()) {
                continue;
            }
            if (s.json != null && onlyMoved(s.json, item.json())) {
                place(s.entity, s.own, item);
            } else {
                if (s.json != null) {
                    world.destroy(s.entity);
                }
                make(s, item);
            }
            s.json = item.json();
        }
        for (int number : gone) {
            world.destroy(shown.remove(number).entity);
        }
    }

    /** The environment the base names (F3-072), or null. */
    String baseEnvironment() {
        return baseLevel == null ? null : baseLevel.environment();
    }

    /** Removes everything; the next {@link #follow} makes it again (an asset changed on disk). */
    void clear() {
        for (Shown s : shown.values()) {
            world.destroy(s.entity);
        }
        shown.clear();
        if (baseLevel != null) {
            baseLevel.unload();
            baseLevel = null;
        }
        baseNames.clear();
        baseShown = false;
    }

    /** The object's entity, or {@link World#NONE}. */
    int entity(int number) {
        Shown s = shown.get(number);
        return s == null ? World.NONE : s.entity;
    }

    /** The object of an entity, or -1 for the base and everything else. */
    int number(int entity) {
        for (Map.Entry<Integer, Shown> e : shown.entrySet()) {
            if (e.getValue().entity == entity) {
                return e.getKey();
            }
        }
        return -1;
    }

    /** Whether the loader could not make the object, so that a plain marker stands for it. */
    boolean isBroken(int number) {
        Shown s = shown.get(number);
        return s != null && s.broken;
    }

    /** Names of the base's entities, which objects must not have. */
    Set<String> baseNames() {
        return baseNames;
    }

    /** The properties of the base's room node (F3-059), or null when the base is no room. */
    JsonValue baseRoom() {
        return baseRoom;
    }

    /** Puts the transform where an object at the given pose would stand, the prefab's own turn included. */
    private void place(int entity, Quaternion own, MapDocument.Item item) {
        Transform t = world.get(entity, Transform.class);
        item.pose(pose);
        t.position.set(pose.position);
        t.rotation.set(pose.rotation).mul(own);
        t.skipInterpolation();
    }

    private void make(Shown s, MapDocument.Item item) {
        s.entity = load(item);
        s.broken = s.entity == World.NONE;
        item.pose(pose);
        if (s.broken) {
            s.entity = world.create();
            Transform t = world.add(s.entity, new Transform());
            t.position.set(pose.position);
            t.rotation.set(pose.rotation);
            t.scale.set(pose.scale);
            t.skipInterpolation();
            world.setName(s.entity, item.name());
            s.own.idt();
        } else {
            s.own.set(pose.rotation).conjugate().mul(world.get(s.entity, Transform.class).rotation);
        }
    }

    /** The object's entity, made as a map with only this object; {@link World#NONE} when the loader cannot make it. */
    int load(MapDocument.Item item) {
        JsonValue alone = document.json(null, null, List.of(item));
        IntArray made;
        try {
            made = loader.setStrict(true).loadData(world, document.id(), alone).entities();
        } catch (LevelException e) {
            made = loader.setStrict(false).loadData(world, document.id(), alone).entities();   // what is right of it
        }
        return made.size == 0 ? World.NONE : made.first();
    }

    private void showBase(String wanted) {
        if (baseLevel != null) {
            baseLevel.unload();
            baseLevel = null;
        }
        baseNames.clear();
        baseRoom = null;
        base = wanted;
        baseShown = true;
        if (wanted == null) {
            return;
        }
        try {
            baseLevel = loader.setStrict(false).load(world, wanted);
        } catch (IllegalArgumentException | LevelException e) {
            return;   // problems() names it
        }
        List<LevelNode> nodes = new ArrayList<>();
        for (int i = 0; i < baseLevel.entities().size; i++) {
            LevelNode node = world.get(baseLevel.entities().get(i), LevelNode.class);
            if (node != null) {
                baseNames.add(node.node);
                nodes.add(node);
            }
        }
        baseRoom = MapRoom.ofBase(nodes);
    }

    /** What the game's loader says about the whole map; loads it into a world of its own. */
    List<String> problems() {
        World checked = new World(false);
        try {
            loader.setStrict(true).loadData(checked, document.id(), document.json());
            return List.of();
        } catch (LevelException e) {
            return new ArrayList<>(e.problems());
        } finally {
            checked.clear();
        }
    }

    /** Whether two versions of an object differ only in position and rotation. */
    private static boolean onlyMoved(JsonValue a, JsonValue b) {
        return same(a, b) && same(b, a);
    }

    private static boolean same(JsonValue a, JsonValue b) {
        for (JsonValue v = a.child; v != null; v = v.next) {
            if (!v.name.equals("position") && !v.name.equals("rotation")
                    && !PrefabDocument.same(v, MapDocument.value(b, v.name))) {
                return false;
            }
        }
        return true;
    }
}
