package dev.ember3d.nav;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.ModelGeometry;
import dev.ember3d.assets.ModelNode;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.SolidParts;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelException;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.scene3d.MapFile;
import dev.ember3d.shapes.LevelShape;
import dev.ember3d.terrain.Terrain;
import dev.ember3d.terrain.TerrainData;
import dev.ember3d.terrain.TerrainPlants;
import dev.ember3d.tiles.TileMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Makes a navmesh's input from a level or map (F3-099), by the property {@code nav} of its nodes and objects:
 * <ul>
 *   <li>{@code walk}, the default of nodes with a {@code collider}: ground where its mesh faces up, a wall where not;
 *       a closed box, pillar or wedge has no walkable inside;</li>
 *   <li>{@code block}: cut out, its top as well;</li>
 *   <li>{@code ignore}: left out though it has a collider;</li>
 *   <li>an area's name ({@link NavAreas}), {@code water}: with a {@code collider}, or if the mesh is an open one such
 *       as a sheet, ground of that area; a closed one without a collider only marks the ground inside it.</li>
 * </ul>
 * Nodes with neither are left out, and so are prefabs: give those a {@link MeshObstacle}.
 *
 * <p>An empty node with {@code navLink} is an off-mesh link between two children whose names are or end with
 * {@code start} and {@code end} ({@code Ledge.start}; Blender's {@code .001} may follow); a map object has these as
 * properties instead, points in its own frame ({@code "start": [0, 3, 0]}). More properties: {@code kind}
 * ({@code jump}, the default, {@code drop}, {@code ladder}, {@code door}, {@code custom}), {@code bothWays} (false),
 * {@code radius} (0.5) and {@code id} (0).
 *
 * <pre>{@code
 * NavInput input = new NavInput();
 * new NavLevelInput(assets).add(level, input);
 * NavMesh mesh = new NavMeshBuilder(settings).build(input);
 * }</pre>
 *
 * <p>The tile maps of a level or map (F3-109) come with it: floors as {@code walk}, walls and blocks as {@code block},
 * or as their tile set says. {@link #tileInput} reads those of a level as they are then, and {@link #version} changes
 * with them, so a {@link NavStreamer} follows a wall that is taken away.
 *
 * <p>Level shapes (F3-170) are {@code walk} without a word, and {@code nav} says otherwise.
 *
 * <p>So does a terrain (F3-113): walkable ground, by the {@code nav} of the layer that is seen most in a cell where its
 * settings give one ({@code block} is cut out there), without its holes. Its
 * waters (F3-115) give the ground under them their word where one can wade, and cut it out where not.
 *
 * <p>With {@link #setTiling} it is also the source of a tiled mesh. For loading, not each frame.
 */
@PublicApi
public final class NavLevelInput implements NavTileSource {

    private static final String LINK = "navLink";
    private static final float FAR = 1e9f;
    /** What a node without a mesh has as its collider: a cube of 1 m. */
    private static final float[] CUBE = {-.5f, -.5f, -.5f, .5f, -.5f, -.5f, .5f, -.5f, .5f, -.5f, -.5f, .5f,
            -.5f, .5f, -.5f, .5f, .5f, -.5f, .5f, .5f, .5f, -.5f, .5f, .5f};
    private static final int[] CUBE_SIDES = {0, 1, 2, 0, 2, 3, 4, 6, 5, 4, 7, 6, 0, 5, 1, 0, 4, 5, 1, 6, 2, 1, 5, 6,
            2, 7, 3, 2, 6, 7, 3, 4, 0, 3, 7, 4};

    private final Assets assets;
    private final JsonReader reader = new JsonReader();
    private final NavInput collected = new NavInput();
    /** Of the levels and maps added; not in {@link #collected}, as they change. */
    private final List<TileMap> tileMaps = new ArrayList<>();
    private final List<Terrain> terrains = new ArrayList<>();
    /** Six corners below, the same above; counter-clockwise from outside. */
    private static final int[] TRUNK = trunk();
    private final NavInput live = new NavInput();
    /** Models read so far, by ID and node. */
    private final Map<String, ModelGeometry> models = new HashMap<>();
    private final Map<String, List<ModelNode>> nodes = new HashMap<>();
    private final Matrix4 box = new Matrix4();
    private int generation;
    private float tileSize;
    private float margin;
    private BoundingBox bounds;

    public NavLevelInput(Assets assets) {
        this.assets = Objects.requireNonNull(assets, "assets");
    }

    /**
     * Adds a loaded level or map where its entities are now, and keeps it for {@link #tileInput}.
     *
     * @return the triangles added
     * @throws LevelException naming every node with a word or link that cannot be; nothing is added then
     */
    public int add(Level level, NavInput out) {
        Reading reading = new Reading();
        read(level, reading);
        reading.tiles.addAll(level.tileMaps());
        if (level.terrain() != null) {
            reading.terrains.add(level.terrain());
        }
        return finish(level.asset(), reading, out);
    }

    /**
     * Keeps a level for {@link #tileInput} only, without the work of handing out all of its ground at once: for what is
     * loaded while playing (F3-183).
     *
     * @throws LevelException as {@link #add(Level, NavInput)}
     */
    void follow(Level level) {
        Reading reading = new Reading();
        read(level, reading);
        reading.tiles.addAll(level.tileMaps());
        if (level.terrain() != null) {
            reading.terrains.add(level.terrain());
        }
        keep(level.asset(), reading, new NavInput(), 0f);
    }

    /**
     * Adds a tile map that no level holds, such as a generated dungeon's (F3-111), and keeps it for {@link #tileInput}.
     *
     * @return as {@link #add(Level, NavInput)}
     */
    public int add(TileMap map, NavInput out) {
        Reading reading = new Reading();
        reading.tiles.add(Objects.requireNonNull(map, "map"));
        return finish(map.asset(), reading, out);
    }

    /**
     * Adds a map's objects where the map puts them, without loading it.
     *
     * @param base also added: the level the map lies over, or null
     * @return as {@link #add(Level, NavInput)}
     */
    public int add(MapFile map, Level base, NavInput out) {
        Reading reading = new Reading();
        if (base != null) {
            read(base, reading);
            reading.tiles.addAll(base.tileMaps());
            if (base.terrain() != null) {
                reading.terrains.add(base.terrain());
            }
        }
        if (map.terrain() != null) {
            List<String> problems = new ArrayList<>();
            Terrain read = Terrain.read(assets, map.terrain().map(), map.terrain().position(), problems);
            problems.forEach(problem -> reading.problems.add(map.terrain().where() + ": " + problem));
            if (read != null) {
                reading.terrains.add(read);
            }
        }
        for (MapFile.Tiles tiles : map.tiles()) {
            List<String> problems = new ArrayList<>();
            TileMap read = TileMap.read(assets, tiles.map(), tiles.pose(), problems);
            problems.forEach(problem -> reading.problems.add(tiles.where() + ": " + problem));
            if (read != null) {
                reading.tiles.add(read);
            }
        }
        for (MapFile.MapObject object : map.objects()) {
            if (object.shape() != null) {
                shape(object.where(), object.properties(), object.shape(), "none".equals(object.collider()),
                        map.worldPose(object, new Matrix4()), reading);
            } else if (object.prefab() == null) {
                node(object.where(), object.properties(), object.model(), null,
                        map.worldPose(object, new Matrix4()), null, reading);
            }
        }
        return finish("map", reading, out);
    }

    /** What one {@code add} has found. */
    private final class Reading {
        final NavInput input = new NavInput();
        final List<TileMap> tiles = new ArrayList<>();
        final List<Terrain> terrains = new ArrayList<>();
        final List<String> problems = new ArrayList<>();

        Reading() {
            if (assets.generation() != generation) {   // reloaded
                generation = assets.generation();
                models.clear();
                nodes.clear();
            }
        }
    }

    private int finish(String name, Reading reading, NavInput out) {
        NavInput tiles = new NavInput();
        keep(name, reading, tiles, FAR);
        out.data.add(reading.input.data);
        out.data.add(tiles.data);
        return reading.input.triangleCount() + tiles.triangleCount();
    }

    /** Checks the words and keeps all; {@code tiles} gets the ground of terrains and tile maps up to {@code far}. */
    private void keep(String name, Reading reading, NavInput tiles, float far) {
        for (TileMap map : reading.tiles) {
            addTiles(map, -far, -far, far, far, tiles, reading.problems);
        }
        for (Terrain terrain : reading.terrains) {
            addTerrain(terrain, -far, -far, far, far, tiles, reading.problems);
        }
        if (!reading.problems.isEmpty()) {
            throw new LevelException("The navmesh input of '" + name + "' has problems", reading.problems);
        }
        collected.data.add(reading.input.data);
        tileMaps.addAll(reading.tiles);
        terrains.addAll(reading.terrains);
    }

    /** The cells that touch a rectangle, each by its layer's word. */
    private static int[] trunk() {
        int[] out = new int[60];
        int n = 0;
        for (int i = 0; i < 6; i++) {
            int j = (i + 1) % 6;
            for (int corner : new int[] {i, j, j + 6, i, j + 6, i + 6}) {
                out[n++] = corner;
            }
        }
        for (int i = 1; i < 5; i++) {
            for (int corner : new int[] {6, 6 + i, 7 + i, 0, i + 1, i}) {
                out[n++] = corner;
            }
        }
        return out;
    }

    private void addTerrain(Terrain terrain, float minX, float minZ, float maxX, float maxZ, NavInput out,
            List<String> problems) {
        TerrainData data = terrain.data();
        int[] areas = new int[terrain.layers()];
        for (int i = 0; i < areas.length; i++) {
            String nav = terrain.layerNav(i);
            if (!NavWord.words().contains(nav)) {
                problems.add(terrain.asset() + ": nav of the layer \"" + terrain.layerName(i) + "\" must be one of "
                        + String.join(", ", NavWord.words()) + " (was \"" + nav + "\")");
                continue;
            }
            areas[i] = nav.equals(NavWord.IGNORE) ? -1 : nav.equals(NavWord.BLOCK) ? NavAreas.NONE : area(nav);
        }
        Map<String, Integer> waters = new HashMap<>();
        waters.put(NavWord.BLOCK, NavAreas.NONE);
        for (String nav : terrain.waterNavs()) {
            if (!NavWord.words().contains(nav)) {
                problems.add(terrain.asset() + ": nav of a water must be one of " + String.join(", ", NavWord.words())
                        + " (was \"" + nav + "\")");
            } else if (!nav.equals(NavWord.BLOCK)) {
                waters.put(nav, nav.equals(NavWord.IGNORE) ? -1 : area(nav));
            }
        }
        Vector3 origin = terrain.origin(new Vector3());
        float spacing = terrain.spacing();
        int x0 = Math.max(0, (int) Math.floor((minX - origin.x) / spacing));
        int z0 = Math.max(0, (int) Math.floor((minZ - origin.z) / spacing));
        int x1 = Math.min(data.cellsX(), (int) Math.ceil((maxX - origin.x) / spacing));
        int z1 = Math.min(data.cellsZ(), (int) Math.ceil((maxZ - origin.z) / spacing));
        if (x0 >= x1 || z0 >= z1) {
            return;
        }
        int width = x1 - x0 + 1;
        float[] heights = new float[width * (z1 - z0 + 1)];
        terrain.copyHeights(x0, z0, width, z1 - z0 + 1, heights);
        out.addHeights(origin.x + x0 * spacing, origin.z + z0 * spacing, spacing, width, z1 - z0 + 1, heights,
                (x, z) -> {
                    String water = terrain.cellWater(x0 + x, z0 + z);
                    return water != null ? waters.getOrDefault(water, NavAreas.NONE)
                            : areas[terrain.cellLayer(x0 + x, z0 + z)];
                });
        addTrunks(terrain.plants(), minX, minZ, maxX, maxZ, out);
    }

    /** The trunks that touch a rectangle, as solid blocks of six sides (F3-116). */
    private static void addTrunks(TerrainPlants plants, float minX, float minZ, float maxX, float maxZ, NavInput out) {
        Vector3 at = new Vector3();
        float[] corners = new float[36];
        for (int tree = 0; tree < plants.trees(); tree++) {
            float radius = plants.hasTree(tree) ? plants.trunkRadius(tree) : 0f;
            if (radius <= 0f) {
                continue;
            }
            plants.treePosition(tree, at);
            if (at.x + radius < minX || at.x - radius > maxX || at.z + radius < minZ || at.z - radius > maxZ) {
                continue;
            }
            for (int i = 0; i < 12; i++) {
                double a = Math.PI / 3 * (i % 6);
                corners[i * 3] = at.x + (float) Math.sin(a) * radius;
                corners[i * 3 + 1] = i < 6 ? at.y - 0.5f - radius : at.y + plants.trunkHeight(tree);
                corners[i * 3 + 2] = at.z + (float) Math.cos(a) * radius;
            }
            out.addSolid(corners, 12, TRUNK, TRUNK.length, null, NavAreas.NONE);
        }
    }

    private void addTiles(TileMap map, float minX, float minZ, float maxX, float maxZ, NavInput out,
            List<String> problems) {
        map.solids(minX, minZ, maxX, maxZ, (nav, parts, pose) -> {
            if (nav.equals(NavWord.IGNORE)) {
                return;
            }
            if (!NavWord.words().contains(nav)) {
                String problem = map.asset() + ": nav of a tile group must be one of "
                        + String.join(", ", NavWord.words()) + " (was \"" + nav + "\")";
                if (!problems.contains(problem)) {
                    problems.add(problem);
                }
                return;
            }
            int area = nav.equals(NavWord.BLOCK) ? NavAreas.NONE : area(nav);
            solid(parts, pose, area, out);
        });
    }

    /** Forgets what was added, for the next level. */
    public void clear() {
        collected.clear();
        tileMaps.clear();
        terrains.clear();
        models.clear();
        nodes.clear();
    }

    private void read(Level level, Reading reading) {
        World world = level.world();
        IntArray entities = level.entities();
        for (int i = 0; i < entities.size; i++) {
            int entity = entities.get(i);
            if (Level.of(world, entity) != level) {   // destroyed since
                continue;
            }
            LevelNode marker = world.get(entity, LevelNode.class);
            String where = marker.level + ", \"" + marker.node + "\"";
            Matrix4 pose = world.transforms().getWorldMatrix(entity, new Matrix4());
            LevelShape shape = level.shape(entity);
            if (shape != null) {
                shape(where, marker.properties, shape, level.isAir(entity), pose, reading);
            } else if ("model".equals(assets.type(marker.level))) {
                node(where, marker.properties, marker.level, marker.node, pose, marker, reading);
            } else {
                Model model = world.get(entity, Model.class);
                node(where, marker.properties, model == null ? null : model.asset, null, pose, null, reading);
            }
        }
    }

    /** A level shape (F3-170) is ground and wall without a word; {@code nav} says otherwise. */
    private void shape(String where, String properties, LevelShape shape, boolean air, Matrix4 pose, Reading reading) {
        String word = properties.contains("\"nav\"") ? reader.parse(properties).getString(NavWord.KEY, NavWord.WALK)
                : air ? NavWord.IGNORE : NavWord.WALK;
        if (word.equals(NavWord.IGNORE)) {
            return;
        }
        if (!NavWord.words().contains(word)) {
            reading.problems.add(where + ": nav must be one of " + String.join(", ", NavWord.words()) + " (was \""
                    + word + "\")");
            return;
        }
        SolidParts parts = shape.solids();
        if (air && !word.equals(NavWord.BLOCK)) {   // marks the ground inside it, as a model without a collider
            float[] corners = parts.vertices();
            int[] sides = parts.indices();
            Matrix4 at = pose;
            for (int i = 0; i < Math.max(1, parts.boxes().length / 6); i++) {
                if (parts.boxes().length > 0) {
                    corners = CUBE;
                    sides = CUBE_SIDES;
                    at = boxPose(parts.boxes(), i * 6, pose);
                }
                mark(corners, corners.length / 3, sides, at, area(word), reading.input);
            }
            return;
        }
        solid(parts, pose, word.equals(NavWord.BLOCK) ? NavAreas.NONE : area(word), reading.input);
    }

    private Matrix4 boxPose(float[] b, int i, Matrix4 pose) {
        return box.set(pose).translate(b[i], b[i + 1], b[i + 2]).scale(2f * b[i + 3], 2f * b[i + 4], 2f * b[i + 5]);
    }

    private void solid(SolidParts parts, Matrix4 pose, int area, NavInput out) {
        for (int i = 0; i < parts.boxes().length; i += 6) {
            out.addSolid(CUBE, CUBE.length / 3, CUBE_SIDES, CUBE_SIDES.length, boxPose(parts.boxes(), i, pose), area);
        }
        if (parts.indices().length > 0) {
            out.addSolid(parts.vertices(), parts.vertices().length / 3, parts.indices(), parts.indices().length, pose,
                    area);
        }
    }

    /**
     * Reads one node or object.
     *
     * @param node of the model, or null for all of it
     * @param links the node whose children are a link's ends, or null
     */
    private void node(String where, String properties, String model, String node, Matrix4 pose, LevelNode links,
            Reading reading) {
        if (!properties.contains("\"nav") && !properties.contains("\"collider\"")) {
            return;
        }
        JsonValue json = reader.parse(properties);
        if (json.has("prefab")) {
            return;
        }
        if (yes(json.get(LINK))) {
            link(where, json, pose, links, reading);
            return;
        }
        boolean collider = json.has("collider");
        String word = json.has(NavWord.KEY) ? json.get(NavWord.KEY).asString() : collider ? NavWord.WALK
                : NavWord.IGNORE;
        if (NavWord.IGNORE.equals(word)) {
            return;
        }
        if (!NavWord.words().contains(word)) {
            reading.problems.add(where + ": nav must be one of " + String.join(", ", NavWord.words()) + " (was \""
                    + word + "\")");
            return;
        }
        float[] vertices = CUBE;
        int[] indices = CUBE_SIDES;
        ModelGeometry geometry = geometry(model, node);
        if (geometry != null) {
            vertices = geometry.vertices;
            indices = geometry.indices;
        }
        NavInput in = reading.input;
        int count = vertices.length / 3;
        if (word.equals(NavWord.BLOCK)) {
            in.addSolid(vertices, count, indices, indices.length, pose, NavAreas.NONE);
        } else if (word.equals(NavWord.WALK) || collider) {
            in.addSolid(vertices, count, indices, indices.length, pose, area(word));
        } else {
            mark(vertices, count, indices, pose, area(word), in);
        }
    }

    private static int area(String word) {
        return word.equals(NavWord.WALK) ? NavAreas.GROUND : NavAreas.find(word);
    }

    /** An area without a collider: closed parts mark the ground inside them, a sheet is ground itself. */
    private static void mark(float[] vertices, int count, int[] indices, Matrix4 pose, int area, NavInput in) {
        NavInput placed = new NavInput();
        placed.addTriangles(vertices, count, indices, indices.length, pose, area);
        List<NavSolids.Solid> solids = NavSolids.find(placed.data.vertices.items, 0, count,
                placed.data.triangles.items, 0, indices.length);
        if (solids.isEmpty()) {
            in.data.add(placed.data);
        }
        for (NavSolids.Solid solid : solids) {
            in.markPrism(solid.outline(), solid.minY(), solid.maxY(), area);
        }
    }

    /** The mesh of a node or model; null if it has none. */
    private ModelGeometry geometry(String model, String node) {
        if (model == null) {
            return null;
        }
        String key = node == null ? model : model + "\n" + node;
        if (!models.containsKey(key)) {
            if (node == null) {
                models.put(key, ModelGeometry.read(assets, model));
            } else {
                models.put(key, hasMesh(model, node) ? ModelGeometry.read(assets, model, node) : null);
            }
        }
        return models.get(key);
    }

    private boolean hasMesh(String model, String node) {
        for (ModelNode each : nodes(model)) {
            if (each.name().equals(node)) {
                return each.mesh();
            }
        }
        return false;
    }

    private List<ModelNode> nodes(String model) {
        return nodes.computeIfAbsent(model, m -> ModelNode.read(assets, m));
    }

    private void link(String where, JsonValue json, Matrix4 pose, LevelNode node, Reading reading) {
        Vector3 start = end("start", where, json, pose, node, reading.problems);
        Vector3 end = end("end", where, json, pose, node, reading.problems);
        String kind = json.getString("kind", "jump");
        NavLinkKind found = null;
        StringBuilder all = new StringBuilder();
        for (NavLinkKind each : NavLinkKind.values()) {
            String name = each.name().toLowerCase(Locale.ROOT);
            all.append(all.length() == 0 ? "" : ", ").append(name);
            if (name.equals(kind)) {
                found = each;
            }
        }
        if (found == null) {
            reading.problems.add(where + ": kind of a navLink must be one of " + all + " (was \"" + kind + "\")");
        }
        float radius = number(json, "radius", 0.5f, where, reading.problems);
        float id = number(json, "id", 0f, where, reading.problems);
        if (!(radius > 0f)) {
            reading.problems.add(where + ": radius of a navLink must be above 0 (was " + radius + ")");
        } else if (start != null && end != null && found != null) {
            reading.input.addLink(start, end, radius, yes(json.get("bothWays")), found, (int) id);
        }
    }

    private static float number(JsonValue json, String key, float fallback, String where, List<String> problems) {
        JsonValue value = json.get(key);
        if (value == null) {
            return fallback;
        }
        if (!value.isNumber()) {
            problems.add(where + ": " + key + " of a navLink must be a number");
            return fallback;
        }
        return value.asFloat();
    }

    /** One end of a link in the world, or null with a problem. */
    private Vector3 end(String which, String where, JsonValue json, Matrix4 pose, LevelNode node,
            List<String> problems) {
        JsonValue point = json.get(which);
        if (point != null) {
            if (point.isArray() && point.size == 3 && point.get(0).isNumber() && point.get(1).isNumber()
                    && point.get(2).isNumber()) {
                return new Vector3(point.getFloat(0), point.getFloat(1), point.getFloat(2)).mul(pose);
            }
            problems.add(where + ": " + which + " of a navLink must be [x, y, z]");
            return null;
        }
        if (node == null) {
            problems.add(where + ": a navLink needs \"" + which + "\": [x, y, z]");
            return null;
        }
        List<ModelNode> all = nodes(node.level);
        for (ModelNode child : all) {
            if (child.parent() >= 0 && all.get(child.parent()).name().equals(node.node)
                    && plain(child.name()).endsWith(which)) {
                return child.local().getTranslation(new Vector3()).mul(pose);
            }
        }
        problems.add(where + ": a navLink needs a child node whose name ends with \"" + which + "\"");
        return null;
    }

    /** A name in lower case without the number Blender gives to copies. */
    private static String plain(String name) {
        int dot = name.lastIndexOf('.');
        boolean numbered = dot > 0 && dot < name.length() - 1;
        for (int i = dot + 1; numbered && i < name.length(); i++) {
            numbered = Character.isDigit(name.charAt(i));
        }
        return (numbered ? name.substring(0, dot) : name).toLowerCase(Locale.ROOT);
    }

    /** Blender writes a tick as true or 1. */
    private static boolean yes(JsonValue value) {
        return value != null && (value.isBoolean() ? value.asBoolean() : value.isNumber() ? value.asFloat() != 0f
                : value.isString() && value.asString().equalsIgnoreCase("true"));
    }

    /**
     * Makes this the source of a tiled mesh's tiles.
     *
     * @param settings the mesh's
     * @param bounds where there are tiles; null for all that was added
     */
    public void setTiling(NavMeshSettings settings, BoundingBox bounds) {
        if (!settings.tiled()) {
            throw new IllegalArgumentException("tileSize is 0: a solo mesh has no tiles");
        }
        tileSize = settings.tileSize;
        margin = settings.tileMargin();
        this.bounds = bounds == null ? null : new BoundingBox(bounds);
    }

    /** {@inheritDoc} From what was added; call {@link #setTiling} first. */
    @Override
    public boolean tileInput(int tileX, int tileZ, NavInput out) {
        if (tileSize == 0f) {
            throw new IllegalStateException("Call setTiling first");
        }
        float x = tileX * tileSize;
        float z = tileZ * tileSize;
        if (bounds != null && (x > bounds.max.x || x + tileSize < bounds.min.x || z > bounds.max.z
                || z + tileSize < bounds.min.z)) {
            return false;
        }
        collected.data.cut(x - margin, z - margin, x + tileSize + margin, z + tileSize + margin, out.data);
        if (!tileMaps.isEmpty() || !terrains.isEmpty()) {
            live.clear();
            for (Terrain terrain : terrains) {
                addTerrain(terrain, x - margin, z - margin, x + tileSize + margin, z + tileSize + margin, live,
                        new ArrayList<>());
            }
            for (TileMap map : tileMaps) {
                addTiles(map, x - margin, z - margin, x + tileSize + margin, z + tileSize + margin, live,
                        new ArrayList<>());
            }
            live.data.cut(x - margin, z - margin, x + tileSize + margin, z + tileSize + margin, out.data);
        }
        return out.triangleCount() > 0;
    }

    /** {@inheritDoc} It changes with the tile maps of the levels that were added. */
    @Override
    public int version(int tileX, int tileZ) {
        int sum = 0;
        float x = tileX * tileSize;
        float z = tileZ * tileSize;
        for (int i = 0; i < tileMaps.size(); i++) {
            sum += tileMaps.get(i).version(x - margin, z - margin, x + tileSize + margin, z + tileSize + margin);
        }
        for (int i = 0; i < terrains.size(); i++) {
            sum += terrains.get(i).version(x - margin, z - margin, x + tileSize + margin, z + tileSize + margin);
        }
        return sum;
    }
}
