package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntIntMap;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.collision.Collider;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.particles.EffectSource;
import dev.ember3d.particles.ParticleEmitter;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.Model;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.SpotLight;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelException;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.terrain.Terrain;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Keeps the editor's world equal to the open map (F3-058). Entities come from the game's own {@link LevelLoader}. Only
 * objects whose JSON changed are made again, and those that only moved or turned are not.
 */
final class MapView {

    private static final Set<String> POSE = Set.of("position", "rotation", "scale", "parent", "attached");
    private static final float SAME_SCALE = 1e-4f;
    private static final List<Class<?>> SHOWING = List.of(PointLight.class, SpotLight.class, DirectionalLight.class,
            ParticleEmitter.class, EffectSource.class, Collider.class);

    private static final class Shown {
        JsonValue json;
        int entity;
        boolean broken;
        boolean concealed;
        TileView tiles;       // of a tile map; its root is the entity
        Terrain terrain;      // its entity stands in the middle; the chunks are nobody's
        List<String> problems = List.of();   // of the same
        /** Its place in the map; the entity has no parent (F3-104). */
        final Matrix4 matrix = new Matrix4();
        final Vector3 scale = new Vector3();   // when it was made
        /** The turn the entity has beyond the object's: the prefab's own. */
        final Quaternion own = new Quaternion();
    }

    private final World world;
    private final LevelLoader loader;
    private final MapDocument document;
    private final Assets assets;
    private final PrefabLibrary prefabs;
    private final Function<String, JsonValue> open;
    private final Map<Integer, Shown> shown = new HashMap<>();
    private final IntMap<Level> levels = new IntMap<>();   // by their first entity, of shapes
    private final IntIntMap numbers = new IntIntMap();   // by entity
    private final Transform pose = new Transform();
    private String base;
    private boolean baseShown;
    private Level baseLevel;
    private final Set<String> baseNames = new HashSet<>();
    private JsonValue baseRoom;
    private Set<Integer> hidden = Set.of();
    private Set<Class<?>> drawn = Set.of();

    /**
     * @param loader its strictness is changed as needed
     * @param open what a file that is open beside this one says with its changes, or null
     */
    MapView(World world, LevelLoader loader, MapDocument document, Assets assets, PrefabLibrary prefabs,
            Function<String, JsonValue> open) {
        this.world = world;
        this.assets = assets;
        this.prefabs = prefabs;
        this.open = open;
        this.loader = loader;
        this.document = document;
    }

    /**
     * Objects that nothing shows of (F3-107), from the next {@link #follow} on.
     *
     * @param drawn components that the dev tools draw, which hidden objects have none of
     */
    void hide(Set<Integer> numbers, Set<Class<?>> drawn) {
        hidden = Set.copyOf(numbers);
        this.drawn = Set.copyOf(drawn);
    }

    /** What makes an entity show goes; the object is made again when it is not hidden any more. */
    private void conceal(int entity) {
        Model model = world.get(entity, Model.class);
        if (model != null) {
            model.visible = false;
        }
        SHOWING.forEach(type -> world.remove(entity, type));
        drawn.forEach(type -> world.remove(entity, type));
        IntArray children = new IntArray();
        world.transforms().getChildren(entity, children);
        for (int i = 0; i < children.size; i++) {
            conceal(children.get(i));
        }
    }

    /** Makes, changes and removes entities until the world shows the state. */
    void follow(MapDocument.State state) {
        follow(new MapTree(state));
    }

    void follow(MapTree tree) {
        MapDocument.State state = tree.state();
        if (!baseShown || !Objects.equals(base, state.base())) {
            showBase(state.base());
        }
        Set<Integer> gone = new HashSet<>(shown.keySet());
        for (MapDocument.Item item : state.items()) {
            gone.remove(item.number());
            Shown s = shown.computeIfAbsent(item.number(), n -> new Shown());
            Matrix4 matrix = tree.matrix(item);
            boolean hide = hidden.contains(item.number());
            boolean showAgain = s.concealed && !hide;
            if (s.json == item.json() && s.concealed == hide && Arrays.equals(s.matrix.val, matrix.val)) {
                continue;
            }
            tree.pose(item, pose);
            if (!showAgain && s.json != null && pose.scale.epsilonEquals(s.scale, SAME_SCALE)
                    && onlyMoved(s.json, item.json())) {
                place(s.entity, s.own);
                if (s.terrain != null) {
                    s.terrain.moveTo(pose.position);
                    s.terrain.update(Long.MAX_VALUE);
                }
            } else {
                if (s.json != null) {
                    destroy(s);
                }
                make(s, tree.alone(item));
                s.scale.set(pose.scale);
                numbers.put(s.entity, item.number());
                s.concealed = false;
            }
            if (hide && !s.concealed) {
                conceal(s.entity);
                s.concealed = true;
            }
            s.json = item.json();
            s.matrix.set(matrix);
        }
        for (int number : gone) {
            destroy(shown.remove(number));
        }
    }

    private void destroy(Shown s) {
        numbers.remove(s.entity, -1);
        if (s.tiles != null) {
            s.tiles.release();
            s.tiles = null;
        }
        if (s.terrain != null) {
            s.terrain.release();
            s.terrain = null;
        }
        s.problems = List.of();
        unload(s.entity);
    }

    /** Removes an entity of {@link #load} with all that was made for it, as the model of a shape. */
    void unload(int entity) {
        Level level = levels.remove(entity);
        if (level != null) {
            level.unload();
        }
        world.destroy(entity);
    }

    /** The environment the base names (F3-072), or null. */
    String baseEnvironment() {
        return baseLevel == null ? null : baseLevel.environment();
    }

    /** Removes everything; the next {@link #follow} makes it again (an asset changed on disk). */
    void clear() {
        for (Shown s : shown.values()) {
            destroy(s);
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

    /** The object of an entity or of one of its prefab's children, or -1 for the base and everything else. */
    int number(int entity) {
        int e = entity;
        while (e != World.NONE && !numbers.containsKey(e)) {
            e = world.transforms().getParent(e);
        }
        return e == World.NONE ? -1 : numbers.get(e, -1);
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

    /** Puts the transform where an object at {@link #pose} stands, the prefab's own turn included. */
    private void place(int entity, Quaternion own) {
        Transform t = world.get(entity, Transform.class);
        t.position.set(pose.position);
        t.rotation.set(pose.rotation).mul(own);
        t.skipInterpolation();
    }

    /** @param item without a parent, at {@link #pose} */
    private void make(Shown s, MapDocument.Item item) {
        if (item.kind().equals(MapDocument.TILES)) {
            makeTiles(s, item);
            return;
        }
        if (item.kind().equals(MapDocument.TERRAIN)) {
            makeTerrain(s, item);
            return;
        }
        s.entity = load(item);
        s.broken = s.entity == World.NONE;
        if (s.broken) {
            s.entity = plain(item);
            s.own.idt();
        } else {
            s.own.set(pose.rotation).conjugate().mul(world.get(s.entity, Transform.class).rotation);
        }
    }

    private int plain(MapDocument.Item item) {
        int entity = world.create();
        Transform t = world.add(entity, new Transform());
        t.position.set(pose.position);
        t.rotation.set(pose.rotation);
        t.scale.set(pose.scale);
        t.skipInterpolation();
        world.setName(entity, item.name());
        return entity;
    }

    private void makeTerrain(Shown s, MapDocument.Item item) {
        s.entity = plain(item);
        s.own.idt();
        List<String> found = new ArrayList<>();
        String id = item.text(MapDocument.TERRAIN);
        try {
            JsonValue changed = open.apply(id);
            s.terrain = Terrain.read(assets, id, changed == null ? null : TerrainDocument.settings(changed),
                    TerrainDocument.heights(changed), TerrainDocument.plants(changed), pose.position, found);
        } catch (RuntimeException e) {   // such as a file that is no terrain
            found.add(e.getMessage());
        }
        if (s.terrain != null) {
            s.terrain.place(world, null, null);
            s.terrain.update(Long.MAX_VALUE);
        }
        s.broken = s.terrain == null;
        s.problems = found.stream().map(p -> document.id() + ", terrain: " + p).toList();
    }

    private void makeTiles(Shown s, MapDocument.Item item) {
        s.entity = plain(item);
        s.own.idt();
        String id = item.text(MapDocument.TILES);
        List<String> found = new ArrayList<>();
        try {
            JsonValue json = open.apply(id);
            s.tiles = TileView.of(world, assets, prefabs, id, json, open.apply(TileView.set(assets, id, json)),
                    s.entity, found);
        } catch (RuntimeException e) {   // such as a file that is no tile map
            found.add(e.getMessage());
        }
        s.broken = s.tiles == null;
        s.problems = found.stream().map(p -> document.id() + ", tiles \"" + item.name() + "\": " + p).toList();
    }

    /**
     * The object's entity, made as a map with only this object, which has no parent; {@link World#NONE} when the
     * loader cannot make it.
     */
    int load(MapDocument.Item item) {
        JsonValue alone = document.json(null, null, List.of(item));
        Level level;
        try {
            level = loader.setStrict(true).loadData(world, document.id(), alone);
        } catch (LevelException e) {
            level = loader.setStrict(false).loadData(world, document.id(), alone);   // what is right of it
        }
        IntArray made = level.entities();
        if (made.size == 0) {
            level.unload();
            return World.NONE;
        }
        if (item.kind().equals(MapDocument.SHAPE)) {
            levels.put(made.first(), level);
        }
        return made.first();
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
        return problems(all -> { });
    }

    /** The same, and gives that world to {@code whole} when nothing is wrong with the map. */
    List<String> problems(Consumer<World> whole) {
        World checked = new World(false);
        try {
            JsonValue json = document.json();
            json.remove(MapDocument.TILES);   // checked when they were made, which takes longer for large ones
            json.remove(MapDocument.TERRAIN);
            loader.setStrict(true).loadData(checked, document.id(), json);
            whole.accept(checked);
            return tileProblems();
        } catch (LevelException e) {
            List<String> out = new ArrayList<>(e.problems());
            out.addAll(tileProblems());
            return out;
        } finally {
            checked.clear();
        }
    }

    private List<String> tileProblems() {
        return shown.values().stream().flatMap(s -> s.problems.stream()).toList();
    }

    /** Whether two versions of an object differ only in where they are; their size is compared in the map. */
    private static boolean onlyMoved(JsonValue a, JsonValue b) {
        JsonValue shape = MapDocument.value(b, MapDocument.SHAPE);
        if (shape != null && shape.has("openings")) {
            return false;   // what stands in them is not the wall's child
        }
        return same(a, b) && same(b, a);
    }

    private static boolean same(JsonValue a, JsonValue b) {
        for (JsonValue v = a.child; v != null; v = v.next) {
            if (!POSE.contains(v.name)
                    && !PrefabDocument.same(v, MapDocument.value(b, v.name))) {
                return false;
            }
        }
        return true;
    }
}
