package dev.ember3d.scene3d;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import com.badlogic.gdx.utils.ObjectIntMap;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.internal.ModelNodes;
import dev.ember3d.collision.Collider;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.LevelWord;
import dev.ember3d.data.MeshRef;
import dev.ember3d.data.PrefabException;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.data.SolidParts;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.Model;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.SpotLight;
import dev.ember3d.shapes.LevelShape;
import dev.ember3d.terrain.Terrain;
import dev.ember3d.tiles.TileMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Turns a level into entities: a glTF {@code "model"} asset authored in Blender (F3-021, ADR3-006), or a map
 * (F3-057, ADR3-013). Of a glTF file, each node of the default scene, by its custom properties (glTF {@code extras}):
 * <ul>
 *   <li>{@code prefab}: the prefab spawns at the node's pose (its rotation and scale combined with the prefab's);
 *       {@code Component.field} and {@code child/path.Component.field} properties are prefab overrides; the node's mesh is a placeholder, not drawn;</li>
 *   <li>{@code spawn}: a marker entity with {@link SpawnPoint} (its mesh, if any, is not drawn);</li>
 *   <li>a punctual light: a {@link DirectionalLight}, {@link PointLight} or {@link SpotLight};</li>
 *   <li>a mesh: an entity drawing the node ({@link Model#node}), unless {@code hidden} is true;
 *       {@code Component.field} properties add and set components, for example {@code "Outline.width": 0.03};</li>
 *   <li>any other node with properties ({@code trigger}, {@code socket}, ...): an entity with a {@code Transform}
 *       only;</li>
 *   <li>{@code collider} ({@code "box"} or {@code "circle"}, not on prefab nodes): a {@link Collider} from the
 *       node's mesh bounds (F3-023), with {@code Collider.field} properties as overrides;</li>
 *   <li>a level word of the {@code ComponentRegistry} such as {@code body} (F3-062, not on prefab nodes): the
 *       component it makes from the node's mesh, also a hidden one, with {@code Component.field} properties as
 *       overrides;</li>
 *   <li>an empty node without properties: nothing (its children are still read).</li>
 * </ul>
 * One node, whatever else it is, may have the property {@code environment}, the level's environment file (F3-072,
 * {@link Level#environment()}); a map has it as a key beside {@code base}.
 *
 * <p> * A map is a JSON asset, {@code maps/<name>.map.json}: objects placed over an optional glTF base. An object has a
 * {@code name}, a pose and at most one of {@code prefab}, {@code spawn} and {@code model}; its {@code set} holds the
 * {@code Component.field} values and its {@code properties} the game's own keys. They work as the glTF properties above.
 *
 * <p>A map object may have a {@code parent} (F3-104): its pose is then relative to that object's, and with
 * {@code "attached": true} its entity becomes a child of the parent's, made in the same step and following it.
 *
 * <p>Every other entity gets a world {@code Transform} (no parenting), and all of them a {@link LevelNode} with the
 * node's properties and the node's name ({@code World.setName}).
 *
 * <pre>{@code
 * Level level = new LevelLoader(context.assets(), context.prefabs()).load(world(), "level.room");
 * int spawn = level.spawnPoints("player", new IntArray()).first();
 * }</pre>
 *
 * <p>Problems with nodes and objects (unknown prefab, component or field, a value of the wrong type, two nodes with one
 * name) are collected with its name. Strict loaders (the default; use it in dev runs) destroy what they made and throw
 * them all in one {@link LevelException}; others log them, skip those properties and report them in
 * {@link Level#problems()}. Loading allocates; call it when a scene starts, not every frame, and use {@link #begin} to
 * load into a world that is being played.
 * <p>The Blender add-on repeats the property rules before export ({@code tools/blender-addon/ember_tools/checks.py},
 * F3-037); change both together.
 */
@PublicApi
public final class LevelLoader {

    private static final Log LOG = Log.get("scene3d");
    /** Turns Ember's light forward (+Z) to glTF's (-Z). */
    private static final Quaternion LIGHT_TURN = new Quaternion(Vector3.Y, 180f);

    private final Assets assets;
    private final PrefabLibrary prefabs;
    private final Map<String, ReadMap> prepared = new HashMap<>();
    private boolean strict = true;

    /** A map read ahead by {@link #prepare}, while its asset still holds the same data. */
    private record ReadMap(JsonValue json, MapFile map, List<String> problems) {
    }

    public LevelLoader(Assets assets, PrefabLibrary prefabs) {
        this.assets = Objects.requireNonNull(assets, "assets");
        this.prefabs = Objects.requireNonNull(prefabs, "prefabs");
    }

    /** Strict loaders (the default) throw node problems; others log them and load the rest. Returns this. */
    public LevelLoader setStrict(boolean strict) {
        this.strict = strict;
        return this;
    }

    public boolean isStrict() {
        return strict;
    }

    /** Loads the level where the file puts it. See {@link #load(World, String, Matrix4)}. */
    public Level load(World world, String levelAssetId) {
        return load(world, levelAssetId, null);
    }

    /**
     * Creates the level's entities, every one moved by {@code placement} (null: as in the file), for example a room
     * placed and turned on a grid. A {@code "json"} asset is read as a map, every other one as a glTF model.
     *
     * @throws IllegalArgumentException if the asset is not a loaded model or map
     * @throws LevelException when strict and a node or object has problems (nothing is left in the world); strict or
     *     not, when a JSON asset is not a map or has another version
     */
    public Level load(World world, String levelAssetId, Matrix4 placement) {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(levelAssetId, "levelAssetId");
        Build build = new Build(world);
        make(read(build, levelAssetId, placement));
        return finish(build, levelAssetId);
    }

    /**
     * Begins to load a level over several frames (F3-094), into a world that is being played: call
     * {@link LevelLoading#step} each frame until it returns true. As {@link #load(World, String, Matrix4)}, except that
     * the entities are made in the order {@link LevelLoading} tells. {@code placement} may change afterwards.
     */
    public LevelLoading begin(World world, String levelAssetId, Matrix4 placement) {
        return begin(world, levelAssetId, placement, null);
    }

    /**
     * The same, for a map that is a piece of a land (F3-183).
     *
     * @param terrain gets the map's terrain before anything of it is made; or null
     */
    public LevelLoading begin(World world, String levelAssetId, Matrix4 placement, Consumer<Terrain> terrain) {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(levelAssetId, "levelAssetId");
        Build build = new Build(world);
        build.onTerrain = terrain;
        Matrix4 at = placement == null ? null : new Matrix4(placement);
        return new LevelLoading(() -> read(build, levelAssetId, at), build.entities,
                new LevelLoading.End() {
                    @Override
                    public Level finish(int[] order) {
                        build.reorder(order);
                        return LevelLoader.this.finish(build, levelAssetId);
                    }

                    @Override
                    public void cancel() {
                        build.destroy();
                    }
                });
    }

    /**
     * Reads a map asset now and keeps it, so that loading it while playing does not read it: about a third of the time
     * of a map of 40 objects (F3-094). Its problems are told when it is loaded. Call it behind a loading screen; an
     * asset that changed since is read again.
     *
     * @throws IllegalArgumentException if the asset is no loaded map
     * @throws LevelException when it is not a map or has another version
     */
    public LevelLoader prepare(String mapAssetId) {
        Objects.requireNonNull(mapAssetId, "mapAssetId");
        JsonValue json = assets.get(mapAssetId, JsonValue.class);
        List<String> problems = new ArrayList<>();
        MapFile map = MapFile.read(mapAssetId, json, prefabs.registry().levelWords(), problems);
        prepared.put(mapAssetId, new ReadMap(json, map, problems));
        return this;
    }

    /** Drops what {@link #prepare} has kept of a map, before its asset is unloaded. */
    public void forget(String mapAssetId) {
        prepared.remove(mapAssetId);
    }

    private MapFile mapFile(String id, JsonValue json, List<String> problems) {
        ReadMap read = prepared.get(id);
        if (read != null && read.json() == json) {
            problems.addAll(read.problems());
            return read.map();
        }
        return MapFile.read(id, json, prefabs.registry().levelWords(), problems);
    }

    /** Lists what a level asset makes, in its file's order. */
    private List<LevelLoading.Part> read(Build build, String id, Matrix4 placement) {
        List<LevelLoading.Part> parts = new ArrayList<>();
        if (isMap(id)) {
            if (!assets.isLoaded(id)) {
                throw new IllegalArgumentException("'" + id + "' is not loaded (its group is not loaded)");
            }
            readMap(build, id, assets.get(id, JsonValue.class), placement, parts);
        } else {
            readNodes(build, id, ModelNodes.read(assets, id), placement, parts);
        }
        return parts;
    }

    private boolean isMap(String id) {
        return "json".equals(assets.type(id));
    }

    private static void make(List<LevelLoading.Part> parts) {
        for (LevelLoading.Part part : parts) {
            part.make().run();
        }
    }

    private Level finish(Build build, String id) {
        if (build.shapes != null && build.shapes.greyboxes() > 0) {
            LOG.debug(id + ": " + build.shapes.greyboxes() + " greybox shape(s) left to be modelled");
        }
        return finish(build, id, isMap(id) ? "Map '" + id + "' has problems" : "Level '" + id
                + "' has invalid nodes");
    }

    /**
     * Loads a map from data that is not an asset (yet), for tools (F3-058): the checks, messages and entities of
     * {@link #load(World, String)}. The data is only read.
     *
     * @param name what messages, {@link Level#asset()} and {@link LevelNode#level} call the map
     * @throws LevelException as for a map asset
     */
    public Level loadData(World world, String name, JsonValue map) {
        Objects.requireNonNull(world, "world");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(map, "map");
        Build build = new Build(world);
        List<LevelLoading.Part> parts = new ArrayList<>();
        readMap(build, name, map, null, parts);
        make(parts);
        return finish(build, name, "Map '" + name + "' has problems");
    }

    private Level finish(Build build, String id, String summary) {
        if (!build.problems.isEmpty()) {
            if (strict) {
                build.destroy();
                throw new LevelException(summary, build.problems);
            }
            for (String p : build.problems) {
                LOG.error(p + " (skipped)");
            }
        }
        build.level = new Level(build.world, id, build.environment, build.entities, build.markers, build.byNode,
                build.parents, build.tiles, build.terrain,
                build.shapes, build.problems);
        return build.level;
    }

    /** What one {@link #load} call has made so far. */
    private static final class Build {
        final World world;
        final IntArray entities = new IntArray();
        final List<LevelNode> markers = new ArrayList<>();
        final ObjectIntMap<String> byNode = new ObjectIntMap<>();
        /** The parents of map objects (F3-104), by the object's name. */
        final Map<String, String> parents = new HashMap<>();
        final Map<String, TileMap> tiles = new LinkedHashMap<>();
        Terrain terrain;
        Consumer<Terrain> onTerrain;
        /** Null without shapes. */
        ShapeModels shapes;
        final List<String> problems = new ArrayList<>();
        final Set<String> names = new HashSet<>();
        /** Null until it is loaded. */
        Level level;
        String environment;
        private String environmentWhere;

        Build(World world) {
            this.world = world;
        }

        /**
         * Counts an entity in under its name. Tile maps also do it later, when a chunk changes: then the new entity
         * takes the place of the one that had the name.
         */
        void add(int entity, LevelNode marker) {
            world.add(entity, marker);
            world.setName(entity, marker.node);
            int old = byNode.get(marker.node, World.NONE);
            int index = old == World.NONE ? -1 : entities.indexOf(old);
            if (index >= 0) {
                entities.set(index, entity);
                markers.set(index, marker);
            } else {
                entities.add(entity);
                markers.add(marker);
            }
            byNode.put(marker.node, entity);
            marker.owner = level;
        }

        /** Takes everything made so far out of the world. */
        void destroy() {
            tiles.values().forEach(TileMap::release);
            if (terrain != null) {
                terrain.release();
            }
            if (shapes != null) {
                shapes.release();
            }
            for (int i = 0; i < entities.size; i++) {
                world.destroy(entities.get(i));
            }
        }

        /** Puts the entities into the file's order, after a load in steps made them in another. */
        void reorder(int[] order) {
            int[] made = entities.toArray();
            List<LevelNode> marked = List.copyOf(markers);
            for (int i = 0; i < order.length; i++) {
                entities.set(i, made[order[i]]);
                markers.set(i, marked.get(order[i]));
            }
        }

        /** Takes the level's environment (F3-072), which everything that names one must agree on. */
        void environment(Assets assets, String id, String where) {
            if (!assets.contains(id) || !"environment".equals(assets.type(id))) {
                problems.add(where + ": the manifest has no environment '" + id + "'");
            } else if (environment != null && !environment.equals(id)) {
                problems.add(where + ": names the environment '" + id + "', but " + environmentWhere + " names '"
                        + environment + "'");
            } else if (environment == null) {
                environment = id;
                environmentWhere = where;
            }
        }
    }

    private void readNodes(Build build, String asset, List<ModelNodes.NodeData> nodes, Matrix4 placement,
            List<LevelLoading.Part> out) {
        Matrix4[] pose = new Matrix4[nodes.size()];
        for (int i = 0; i < nodes.size(); i++) {
            ModelNodes.NodeData node = nodes.get(i);
            Matrix4 parent = node.parent >= 0 ? pose[node.parent] : placement;
            pose[i] = parent == null ? new Matrix4(node.local) : new Matrix4(parent).mul(node.local);
            String where = asset + ", node \"" + node.name + "\"";
            if (!build.names.add(node.name)) {
                build.problems.add(where + ": another node has the same name");
                continue;
            }
            Properties props = Properties.of(node.extras, prefabs.registry());
            if (props.environment != null) {
                build.environment(assets, props.environment, where);
            }
            Model model = null;
            if (node.mesh && !props.hidden) {
                model = new Model(asset);
                model.node = node.name;
            }
            Matrix4 at = pose[i];
            Model drawn = model;
            out.add(new LevelLoading.Part(props.order(), () -> place(build, asset, node.name, where, at, props,
                    node.light, drawn, node.mesh ? new MeshRef(asset, node.name, node.bounds) : MeshRef.NONE)));
        }
    }

    private void readMap(Build build, String id, JsonValue json, Matrix4 placement, List<LevelLoading.Part> out) {
        MapFile map = mapFile(id, json, build.problems);
        if (map.environment() != null) {
            build.environment(assets, map.environment(), id);
        }
        if (map.base() != null) {
            List<ModelNodes.NodeData> nodes = null;
            try {
                nodes = ModelNodes.read(assets, map.base());
            } catch (IllegalArgumentException e) {
                build.problems.add(id + ", base: " + e.getMessage());
            }
            if (nodes != null) {
                readNodes(build, map.base(), nodes, placement, out);
            }
        }
        if (map.terrain() != null) {
            readTerrain(build, id, map.terrain(), placement, out);
        }
        for (MapFile.Tiles tiles : map.tiles()) {
            readTiles(build, id, tiles, placement, out);
        }
        Map<String, BoundingBox> boxes = new HashMap<>();
        List<MapFile.MapObject> usable = new ArrayList<>();
        Map<String, List<MapFile.MapObject>> attached = new HashMap<>();
        for (MapFile.MapObject object : map.objects()) {
            if (!build.names.add(object.name())) {
                build.problems.add(object.where() + ": the base has a node with this name");
                continue;
            }
            usable.add(object);
            if (object.parent() != null) {
                build.parents.put(object.name(), object.parent());
            }
            if (object.attached()) {
                attached.computeIfAbsent(object.parent(), name -> new ArrayList<>()).add(object);
            }
        }
        Set<String> own = new HashSet<>();
        if (!attached.isEmpty()) {
            usable.forEach(object -> own.add(object.name()));
        }
        for (MapFile.MapObject object : usable) {
            if (!object.attached() || !own.contains(object.parent())) {
                out.add(new LevelLoading.Part(order(object, attached),
                        () -> placeWithAttached(build, id, map, object, World.NONE, placement, boxes, attached)));
            }
        }
    }

    /** A terrain is a part for each of its chunks, too. */
    private void readTerrain(Build build, String id, MapFile.Land land, Matrix4 placement,
            List<LevelLoading.Part> out) {
        Vector3 at = land.position();
        if (placement != null) {
            float[] m = placement.val;
            if (Math.abs(m[Matrix4.M00] - 1f) > 1e-5f || Math.abs(m[Matrix4.M11] - 1f) > 1e-5f
                    || Math.abs(m[Matrix4.M22] - 1f) > 1e-5f) {
                build.problems.add(land.where() + ": a map with a terrain can be moved, but not turned or scaled");
                return;
            }
            at = placement.getTranslation(new Vector3()).add(at == null ? Vector3.Zero : at);
        }
        List<String> problems = new ArrayList<>();
        Terrain terrain = Terrain.read(assets, land.map(), at, problems);
        for (String problem : problems) {
            build.problems.add(land.where() + ": " + problem);
        }
        if (terrain == null) {
            return;
        }
        build.terrain = terrain;
        if (build.onTerrain != null) {
            build.onTerrain.accept(terrain);
        }
        out.add(new LevelLoading.Part(LevelLoading.Order.PLAIN, () -> {
            terrain.place(build.world, prefabs.registry(), (entity, name) ->
                    build.add(entity, new LevelNode(id, "terrain " + name, "{}")));
            terrain.update(0L);
        }));
        for (int i = terrain.waiting(); i > 1; i--) {
            out.add(new LevelLoading.Part(LevelLoading.Order.PLAIN, () -> terrain.update(0L)));
        }
    }

    /** A tile map is a part for each of its chunks. */
    private void readTiles(Build build, String id, MapFile.Tiles tiles, Matrix4 placement,
            List<LevelLoading.Part> out) {
        List<String> problems = new ArrayList<>();
        Matrix4 pose = placement == null ? tiles.pose() : new Matrix4(placement).mul(tiles.pose());
        TileMap map = TileMap.read(assets, tiles.map(), pose, problems);
        for (String problem : problems) {
            build.problems.add(tiles.where() + ": " + problem);
        }
        if (map == null) {
            return;
        }
        boolean known = true;
        for (String prefab : map.prefabs()) {
            if (!prefabs.contains(prefab)) {
                build.problems.add(tiles.where() + ": a piece brings \"" + prefab + "\", which is no prefab");
                known = false;
            }
        }
        PrefabLibrary brought = known ? prefabs : null;
        build.tiles.put(tiles.name(), map);
        out.add(new LevelLoading.Part(LevelLoading.Order.PLAIN, () -> {
            map.place(build.world, prefabs.registry(), brought, (entity, name) ->
                    build.add(entity, new LevelNode(id, tiles.name() + " " + name, "{}")));
            map.update(0L);
        }));
        for (int i = map.waiting(); i > 1; i--) {
            out.add(new LevelLoading.Part(LevelLoading.Order.PLAIN, () -> map.update(System.nanoTime())));
        }
    }

    /** When an object and what is attached to it are made: all at once, with the latest of them. */
    private static LevelLoading.Order order(MapFile.MapObject object,
            Map<String, List<MapFile.MapObject>> attached) {
        LevelLoading.Order latest = LevelLoading.Order.of(object.prefab() != null, !object.set().isEmpty());
        for (MapFile.MapObject child : attached.getOrDefault(object.name(), List.of())) {
            LevelLoading.Order its = order(child, attached);
            latest = its.compareTo(latest) > 0 ? its : latest;
        }
        return latest;
    }

    private void placeWithAttached(Build build, String id, MapFile map, MapFile.MapObject object, int parent,
            Matrix4 placement, Map<String, BoundingBox> boxes, Map<String, List<MapFile.MapObject>> attached) {
        int entity = placeObject(build, id, map, object, placement, boxes);
        if (entity != World.NONE && parent != World.NONE) {
            build.world.transforms().setParent(entity, parent);   // where it is
        }
        for (MapFile.MapObject child : attached.getOrDefault(object.name(), List.of())) {
            placeWithAttached(build, id, map, child, entity, placement, boxes, attached);
        }
    }

    /**
     * Makes one map object and returns its entity, or {@link World#NONE}; {@code boxes} keeps the bounds of the map's
     * models.
     */
    private int placeObject(Build build, String id, MapFile map, MapFile.MapObject object, Matrix4 placement,
            Map<String, BoundingBox> boxes) {
        if (object.shape() != null) {
            return placeShape(build, id, map, object, placement);
        }
        Model model = null;
        MeshRef mesh = MeshRef.NONE;
        if (object.model() != null) {
            try {
                if (!boxes.containsKey(object.model())) {
                    boxes.put(object.model(), boundsOf(ModelNodes.read(assets, object.model())));
                }
            } catch (IllegalArgumentException e) {
                build.problems.add(object.where() + ": model " + e.getMessage());
                return World.NONE;
            }
            model = new Model(object.model());
            mesh = new MeshRef(object.model(), null, boxes.get(object.model()));
        }
        Matrix4 pose = map.worldPose(object, new Matrix4());
        if (placement != null) {
            pose.mulLeft(placement);
        }
        return place(build, id, object.name(), object.where(), pose, Properties.of(object), null, model, mesh);
    }

    /** Makes a shape (F3-170): drawn, solid, and with what stands in its openings. */
    private int placeShape(Build build, String id, MapFile map, MapFile.MapObject object, Matrix4 placement) {
        LevelShape shape = object.shape();
        for (String material : shape.materials()) {
            if (!LevelShape.GREYBOX.contains(material)
                    && !(assets.contains(material) && "material".equals(assets.type(material)))) {
                build.problems.add(object.where() + ": the shape's material '" + material
                        + "' is none of the project's and none of " + String.join(", ", LevelShape.GREYBOX));
                return World.NONE;
            }
        }
        if (build.shapes == null) {
            build.shapes = new ShapeModels(assets, build.world, id);
        }
        Properties props = Properties.of(object);
        boolean air = "none".equals(object.collider());
        if (air) {
            props.collider = null;
        }
        String modelId = object.seen() || !props.words.isEmpty() ? build.shapes.model(shape) : null;
        Model model = null;
        if (object.seen()) {
            model = new Model(modelId);
            model.fixed = object.set().isEmpty() && !object.attached();   // component values may make it move
        }
        Matrix4 pose = map.worldPose(object, new Matrix4());
        if (placement != null) {
            pose.mulLeft(placement);
        }
        int entity = place(build, id, object.name(), object.where(), pose, props, null, model,
                new MeshRef(modelId, null, shape.bounds(new BoundingBox())), air ? null : shape);
        if (entity == World.NONE) {
            return World.NONE;
        }
        build.shapes.add(entity, shape, air);
        if (!air && object.collider() == null) {
            colliders(build, id, object, entity, shape);
        }
        openings(build, id, object, pose, entity, shape);
        return entity;
    }

    /** What the entity cannot have itself, as a wall has several, are children. */
    private static void colliders(Build build, String id, MapFile.MapObject object, int entity, LevelShape shape) {
        World world = build.world;
        List<Collider> all = shape.colliders(world.get(entity, Transform.class).scale.y);
        if (all.size() == 1 && !world.has(entity, Collider.class)) {
            world.add(entity, all.get(0));
        } else if (all.size() > 1) {
            for (int i = 0; i < all.size(); i++) {
                int part = world.create();
                world.add(part, new Transform());
                world.transforms().attach(part, entity);
                world.add(part, all.get(i));
                build.add(part, new LevelNode(id, object.name() + " solid " + i, "{}"));
            }
        }
    }

    private void openings(Build build, String id, MapFile.MapObject object, Matrix4 pose, int wall,
            LevelShape shape) {
        for (int i = 0; i < shape.openings().size(); i++) {
            LevelShape.Opening opening = shape.openings().get(i);
            if (opening.prefab() == null) {
                continue;
            }
            Vector3 at = new Vector3(opening.x(), opening.y(), 0f).mul(pose);
            Quaternion turn = rotationOf(pose, scaleOf(pose, new Vector3()), new Quaternion());
            Properties props = new Properties();
            props.prefab = opening.prefab();
            int entity = spawnPrefab(build.world, props, at, turn, new Vector3(1f, 1f, 1f),
                    object.where() + ", opening " + (i + 1), build.problems);
            if (entity != World.NONE) {
                if (!object.set().isEmpty() || object.attached()) {
                    build.world.transforms().setParent(entity, wall);
                }
                build.add(entity, new LevelNode(id, object.name() + " opening " + (i + 1), "{}"));
            }
        }
    }

    /** The box around all meshes of a model, in the model's frame; null without meshes. */
    private static BoundingBox boundsOf(List<ModelNodes.NodeData> nodes) {
        BoundingBox all = new BoundingBox().inf();
        Matrix4[] pose = new Matrix4[nodes.size()];
        for (int i = 0; i < nodes.size(); i++) {
            ModelNodes.NodeData node = nodes.get(i);
            pose[i] = node.parent < 0 ? node.local : new Matrix4(pose[node.parent]).mul(node.local);
            if (node.bounds != null && node.bounds.isValid()) {
                all.ext(new BoundingBox(node.bounds).mul(pose[i]));
            }
        }
        return all.isValid() ? all : null;
    }

    /**
     * Makes the entity of one glTF node or map object, if it has one.
     *
     * @param asset the level the node or object is from
     * @param light the node's light, or null
     * @param model what to draw when it is no prefab, spawn point or light; null for nothing
     * @param mesh what a {@code collider} or a level word is made from; without bounds they take a 1 m box
     * @return the entity, or {@link World#NONE}
     */
    private int place(Build build, String asset, String name, String where, Matrix4 pose, Properties props,
            ModelNodes.LightData light, Model model, MeshRef mesh) {
        return place(build, asset, name, where, pose, props, light, model, mesh, null);
    }

    /** @param solid made solid for every module, unless a word such as {@code body} says otherwise; or null */
    private int place(Build build, String asset, String name, String where, Matrix4 pose, Properties props,
            ModelNodes.LightData light, Model model, MeshRef mesh, LevelShape solid) {
        World world = build.world;
        List<String> problems = build.problems;
        Vector3 position = pose.getTranslation(new Vector3());
        Vector3 scale = scaleOf(pose, new Vector3());
        Quaternion rotation = rotationOf(pose, scale, new Quaternion());
        int entity = World.NONE;
        if (props.prefab != null) {
            entity = spawnPrefab(world, props, position, rotation, scale, where, problems);
        } else if (props.spawn != null) {
            entity = create(world, position, rotation, scale);
            world.add(entity, new SpawnPoint(props.spawn));
        } else if (light != null) {
            entity = create(world, position, rotation.mul(LIGHT_TURN), scale);
            addLight(world, entity, light, where, problems);
        } else if (model != null) {
            entity = create(world, position, rotation, scale);
            world.add(entity, model);
        } else if (props.any) {
            entity = create(world, position, rotation, scale);
        }
        if (entity == World.NONE) {
            return World.NONE;
        }
        if (props.collider != null && props.prefab == null) {
            addCollider(world, entity, props.collider, mesh.bounds(), scale, where, problems);
        }
        if (solid != null) {
            SolidParts parts = solid.solids();
            for (String word : prefabs.registry().levelWords()) {
                if (!props.words.containsKey(word)) {
                    prefabs.registry().levelWord(word).applySolid(world, entity, parts);
                }
            }
        }
        if (props.prefab == null) {
            for (Map.Entry<String, String> word : props.words.entrySet()) {
                addWord(world, entity, prefabs.registry().levelWord(word.getKey()), word.getValue(), mesh, where,
                        problems);
            }
        }
        if (props.prefab == null && !props.fields.isEmpty()) {
            try {
                prefabs.set(world, entity, props.fields);
            } catch (PrefabException e) {
                for (String p : e.problems()) {
                    problems.add(where + ": " + p);
                }
            }
        }
        LevelNode marker = new LevelNode(asset, name, props.json);
        build.add(entity, marker);
        return entity;
    }

    private int spawnPrefab(World world, Properties props, Vector3 position, Quaternion rotation, Vector3 scale,
            String where, List<String> problems) {
        int entity;
        try {
            entity = prefabs.spawn(world, props.prefab, position.x, position.y, position.z, props.fields);
        } catch (PrefabException e) {
            for (String p : e.problems()) {
                problems.add(where + ": " + p);
            }
            return World.NONE;
        } catch (IllegalArgumentException e) {
            problems.add(where + ": " + e.getMessage());
            return World.NONE;
        }
        Transform t = world.get(entity, Transform.class);
        Quaternion own = new Quaternion(t.rotation);
        t.rotation.set(rotation).mul(own);   // the node's turn, then the prefab's
        t.scale.scl(scale);
        t.skipInterpolation();
        return entity;
    }

    /**
     * The scale of a translate-rotate-scale matrix: its column lengths. ({@code Matrix4.getScale} measures rows,
     * which swaps the axes of a turned, unevenly scaled node.)
     */
    static Vector3 scaleOf(Matrix4 m, Vector3 out) {
        float[] v = m.val;
        return out.set(Vector3.len(v[Matrix4.M00], v[Matrix4.M10], v[Matrix4.M20]),
                Vector3.len(v[Matrix4.M01], v[Matrix4.M11], v[Matrix4.M21]),
                Vector3.len(v[Matrix4.M02], v[Matrix4.M12], v[Matrix4.M22]));
    }

    /**
     * The rotation of a translate-rotate-scale matrix with that {@link #scaleOf scale}: its columns divided by their
     * lengths. ({@code Matrix4.getRotation(q, true)} normalizes rows, which tilts a turned, unevenly scaled node; found
     * with the Blender add-on's samples, F3-037.)
     */
    static Quaternion rotationOf(Matrix4 m, Vector3 scale, Quaternion out) {
        float[] v = m.val;
        float sx = scale.x == 0f ? 1f : 1f / scale.x;
        float sy = scale.y == 0f ? 1f : 1f / scale.y;
        float sz = scale.z == 0f ? 1f : 1f / scale.z;
        return out.setFromAxes(false,
                v[Matrix4.M00] * sx, v[Matrix4.M01] * sy, v[Matrix4.M02] * sz,
                v[Matrix4.M10] * sx, v[Matrix4.M11] * sy, v[Matrix4.M12] * sz,
                v[Matrix4.M20] * sx, v[Matrix4.M21] * sy, v[Matrix4.M22] * sz);
    }

    private static int create(World world, Vector3 position, Quaternion rotation, Vector3 scale) {
        int entity = world.create();
        Transform t = new Transform();
        t.teleport(position);
        t.rotation.set(rotation);
        t.scale.set(scale);
        t.skipInterpolation();
        world.add(entity, t);
        return entity;
    }

    /**
     * The {@code collider} property (F3-023): a box of the node's mesh bounds on X and Z, or a circle of their larger
     * half, reaching over the bounds' height; a 1 m box for nodes without a mesh. The entity's scale scales the shape
     * on X and Z; the height range is scaled here.
     */
    private static void addCollider(World world, int entity, String kind, BoundingBox bounds, Vector3 scale,
            String where, List<String> problems) {
        Collider c = new Collider();
        switch (kind) {
            case "box" -> c.shape = Collider.Shape.BOX;
            case "circle" -> c.shape = Collider.Shape.CIRCLE;
            default -> {
                problems.add(where + ": collider must be \"box\" or \"circle\" (was \"" + kind + "\")");
                return;
            }
        }
        if (bounds != null && bounds.isValid()) {
            c.halfX = (bounds.max.x - bounds.min.x) / 2f;
            c.halfZ = (bounds.max.z - bounds.min.z) / 2f;
            c.radius = Math.max(c.halfX, c.halfZ);
            c.offsetX = (bounds.max.x + bounds.min.x) / 2f;
            c.offsetZ = (bounds.max.z + bounds.min.z) / 2f;
            c.minY = bounds.min.y * scale.y;
            c.maxY = bounds.max.y * scale.y;
        }
        world.add(entity, c);
    }

    /** A level word (F3-062): its component, or a problem naming the values it takes. */
    private static void addWord(World world, int entity, LevelWord word, String value, MeshRef mesh, String where,
            List<String> problems) {
        List<String> values = word.values();
        if (!values.contains(value)) {
            StringBuilder all = new StringBuilder();
            for (int i = 0; i < values.size(); i++) {
                all.append(i == 0 ? "" : i == values.size() - 1 ? " or " : ", ").append('"').append(values.get(i))
                        .append('"');
            }
            problems.add(where + ": " + word.key() + " must be " + all + " (was \"" + value + "\")");
            return;
        }
        String reason = word.apply(world, entity, mesh, value);
        if (reason != null) {
            problems.add(where + ": " + reason);
        }
    }

    private static void addLight(World world, int entity, ModelNodes.LightData light, String where,
            List<String> problems) {
        switch (light.type == null ? "" : light.type) {
            case "directional" -> {
                DirectionalLight c = new DirectionalLight();
                c.color.set(light.r, light.g, light.b, 1f);
                c.intensity = light.intensity;
                world.add(entity, c);
            }
            case "point" -> {
                PointLight c = new PointLight();
                c.color.set(light.r, light.g, light.b, 1f);
                c.intensity = light.intensity;
                if (!Float.isNaN(light.range)) {
                    c.range = light.range;
                }
                world.add(entity, c);
            }
            case "spot" -> {
                SpotLight c = new SpotLight();
                c.color.set(light.r, light.g, light.b, 1f);
                c.intensity = light.intensity;
                if (!Float.isNaN(light.range)) {
                    c.range = light.range;
                }
                c.innerAngle = light.innerAngle;
                c.outerAngle = light.outerAngle;
                world.add(entity, c);
            }
            default -> problems.add(where + ": unknown light type \"" + light.type + "\"");
        }
    }

    /** {@code Component.field}, or that of a prefab's child: {@code post/lamp.Component.field} (F3-105). */
    private static boolean isField(String key) {
        int dot = key.indexOf('.');
        if (dot <= 0) {
            return false;
        }
        return Character.isUpperCase(key.charAt(0))
                || key.indexOf('.', dot + 1) > dot + 1 && Character.isUpperCase(key.charAt(dot + 1));
    }

    /** A node's custom properties, sorted by use. */
    private static final class Properties {
        String prefab;
        String spawn;
        String collider;
        /** Values of the registry's level words, by key. */
        final Map<String, String> words = new LinkedHashMap<>();
        boolean hidden;
        String environment;
        /** Whether the node has any property. */
        boolean any;
        final Map<String, Object> fields = new LinkedHashMap<>();
        String json = "{}";

        /** When a staged load makes it. */
        LevelLoading.Order order() {
            return LevelLoading.Order.of(prefab != null, !fields.isEmpty());
        }

        static Properties of(MapFile.MapObject object) {
            Properties p = new Properties();
            p.prefab = object.prefab();
            p.spawn = object.spawn();
            p.collider = object.collider();
            p.words.putAll(object.words());
            p.any = true;
            p.fields.putAll(object.set());
            p.json = object.properties();
            return p;
        }

        static Properties of(JsonValue extras, ComponentRegistry registry) {
            Properties p = new Properties();
            if (extras == null || !extras.isObject() || extras.child == null) {
                return p;
            }
            p.any = true;
            p.json = extras.toJson(JsonWriter.OutputType.json);
            for (JsonValue v = extras.child; v != null; v = v.next) {
                String key = v.name;
                switch (key) {
                    case "prefab" -> p.prefab = v.asString();
                    case "spawn" -> p.spawn = v.asString();
                    case "collider" -> p.collider = v.asString();
                    case "environment" -> p.environment = v.asString();
                    case "hidden" -> p.hidden = v.isBoolean() ? v.asBoolean() : v.isNumber() && v.asFloat() != 0f;
                    default -> {
                        if (isField(key)) {
                            p.fields.put(key, v);
                        } else if (registry.levelWord(key) != null) {
                            p.words.put(key, v.asString());
                        }
                    }
                }
            }
            return p;
        }
    }
}
