package dev.ember3d.terrain;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.TextureData;
import com.badlogic.gdx.graphics.glutils.FileTextureData;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.MeshData;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.navgrid.NavAgent;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.render.Model;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A hand-made landscape (F3-113). A map names it, and loading the map draws it and makes it solid, so most games only
 * ask it things:
 *
 * <pre>{@code
 * Terrain land = level.terrain();
 * float y = land.heightAt(x, z);                    // NaN outside and over a hole
 * String under = land.layerName(land.layerAt(x, z)); // "grass": the sound of a step
 * }</pre>
 *
 * <p>It lies around its position, not turned or scaled: 256 m reach from -128 to 128. Places are in the world, in
 * metres. What is asked, drawn and solid is the same ground: each cell is cut from its (x, z) corner to its
 * (x + 1, z + 1) corner, and a missing sample opens every triangle that touches it. Drawn by chunks of 64 x 64 cells, a
 * draw call each. Asking makes no garbage and takes the same short time everywhere; only {@link #raycast} takes longer
 * the farther it goes. Render thread.
 */
@PublicApi
public final class Terrain {

    /** Is told each entity a placed terrain makes, with a name for it that no other of its has. */
    @FunctionalInterface
    @PublicApi
    public interface Made {
        void made(int entity, String name);
    }

    private static final int CHUNK = TerrainData.CHUNK;
    private static final int SIDE = CHUNK + 1;

    private static final class Chunk {
        final int x;
        final int z;
        int entity = World.NONE;
        String model;
        int indices;
        boolean looks = true;
        boolean solid = true;
        int version;

        Chunk(int x, int z) {
            this.x = x;
            this.z = z;
        }
    }

    private final Assets assets;
    private final String id;
    private final TerrainData data;
    private TerrainStyle style;
    private float guideLines;
    private float guideSteep;
    final Vector3 origin = new Vector3();
    private final float spacing;
    private final Chunk[] chunks;
    private World world;
    private TerrainSystem system;
    private ComponentRegistry registry;
    private Made made = (entity, name) -> { };
    private MeshData mesh;
    private String material;
    private int names;
    private int reloads;
    private List<TerrainLake> lakes;          // null: to be found anew
    private boolean lakesShown;
    private int lakeVersion;
    private String lakeMaterial;              // of those without one of their own
    private final IntArray lakeEntities = new IntArray();
    private final List<String> lakeModels = new ArrayList<>();
    private final TerrainPlants plants;
    private Beyond beyond;

    private Terrain(Assets assets, String id, TerrainData data, TerrainStyle style, Vector3 position,
            TerrainPlantData plantData) {
        this.assets = assets;
        this.id = id;
        this.data = data;
        this.style = style;
        spacing = data.spacing();
        origin.set(position == null ? Vector3.Zero : position).sub(data.cellsX() * spacing / 2f, 0f,
                data.cellsZ() * spacing / 2f);
        int across = data.cellsX() / CHUNK;
        chunks = new Chunk[across * (data.cellsZ() / CHUNK)];
        for (int i = 0; i < chunks.length; i++) {
            chunks[i] = new Chunk(i % across, i / across);
        }
        reloads = assets.generation();
        plants = new TerrainPlants(this, assets, style, plantData);
    }

    /**
     * Reads a terrain without placing it, for tools; the level loader does it for a map's own.
     *
     * @param position its middle, at height 0 of its numbers; null for the origin
     * @return the terrain, or null with the reasons added to {@code problems}
     */
    public static Terrain read(Assets assets, String id, Vector3 position, List<String> problems) {
        return read(assets, id, null, null, null, position, problems);
    }

    /**
     * The same with content in place of the files, for an editor that shows changes before they are saved.
     *
     * @param settings what the {@code .terrain.json} would say, or null for the asset {@code id}
     * @param data the numbers, which are used and not copied, or null for the asset the settings name
     * @param plants the same for its plants
     */
    public static Terrain read(Assets assets, String id, JsonValue settings, TerrainData data, TerrainPlantData plants,
            Vector3 position, List<String> problems) {
        Objects.requireNonNull(assets, "assets");
        Objects.requireNonNull(id, "id");
        TerrainStyle style = TerrainStyle.read(assets, id, settings, problems);
        if (style == null || data == null && style.data == null) {
            return null;
        }
        if (data == null) {
            if (!"binary".equals(assets.type(style.data)) || !assets.isLoaded(style.data)) {
                problems.add(id + ": \"data\": '" + style.data + "' is no loaded .terrain file (type \"binary\" in the "
                        + "manifest)");
                return null;
            }
            try {
                data = TerrainData.read(assets.get(style.data, byte[].class));
            } catch (IllegalArgumentException e) {
                problems.add(assets.path(style.data) + ": " + e.getMessage());
                return null;
            }
        }
        if (plants == null && style.plants != null) {
            if (!"binary".equals(assets.type(style.plants)) || !assets.isLoaded(style.plants)) {
                problems.add(id + ": \"plants\": '" + style.plants + "' is no loaded .plants file (type \"binary\" in "
                        + "the manifest)");
            } else {
                try {
                    plants = TerrainPlantData.read(assets.get(style.plants, byte[].class));
                } catch (IllegalArgumentException e) {
                    problems.add(assets.path(style.plants) + ": " + e.getMessage());
                }
            }
        }
        if (plants != null && (plants.width() != (int) Math.ceil(data.cellsX() * data.spacing())
                || plants.depth() != (int) Math.ceil(data.cellsZ() * data.spacing()))) {
            problems.add(id + ": its plants are for " + plants.width() + " x " + plants.depth() + " m; open it in the "
                    + "editor and save it");
            plants = null;
        }
        return new Terrain(assets, id, data, style, position, plants);
    }

    /** The heights just outside a terrain that is a piece of a larger land (F3-183). */
    @FunctionalInterface
    public interface Beyond {
        /** As {@link TerrainData#height}, for samples one step outside; NaN if there is nothing. */
        float height(int x, int z);
    }

    /**
     * Has the light at the edges fit to the terrain beside it. The heights at the edge itself must be the same in both.
     * Call it before the chunks are made.
     */
    public void setBeyond(Beyond beyond) {
        this.beyond = beyond;
    }

    /** A height for the slope at the edge: of the terrain beside this one if it is known. */
    private float near(int x, int z) {
        if (beyond != null && (x < 0 || z < 0 || x > data.cellsX() || z > data.cellsZ())) {
            float height = beyond.height(x, z);
            if (!Float.isNaN(height)) {
                return height;
            }
        }
        return data.near(x, z);
    }

    /** Its grass and trees (F3-116); there may be none. */
    public TerrainPlants plants() {
        return plants;
    }

    /** The asset ID of the settings. */
    public String asset() {
        return id;
    }

    /** Its numbers. After changing them call {@link #changed}. */
    public TerrainData data() {
        return data;
    }

    /** Metres between two samples. */
    public float spacing() {
        return spacing;
    }

    /** Metres along X. */
    public float sizeX() {
        return data.cellsX() * spacing;
    }

    /** Metres along Z. */
    public float sizeZ() {
        return data.cellsZ() * spacing;
    }

    /** Where sample (0, 0) lies: its smallest x and z, and what its heights count from. */
    public Vector3 origin(Vector3 out) {
        return out.set(origin);
    }

    // ---- Asking ----

    /** Which triangle of a cell a place is in, and where; false outside and over a hole. */
    private boolean cell(float x, float z) {
        float fx = (x - origin.x) / spacing;
        float fz = (z - origin.z) / spacing;
        if (!(fx >= 0f && fz >= 0f && fx <= data.cellsX() && fz <= data.cellsZ())) {
            return false;
        }
        cellX = Math.min(data.cellsX() - 1, (int) fx);
        cellZ = Math.min(data.cellsZ() - 1, (int) fz);
        inX = fx - cellX;
        inZ = fz - cellZ;
        boolean near = inX > inZ;   // the triangle with the (x + 1, z) corner
        return !data.hole(cellX, cellZ) && !data.hole(cellX + 1, cellZ + 1)
                && !(near ? data.hole(cellX + 1, cellZ) : data.hole(cellX, cellZ + 1));
    }

    private int cellX;
    private int cellZ;
    private float inX;
    private float inZ;
    private float riseX;
    private float riseZ;

    /** The triangle's height at the place {@link #cell} found, with its rises a cell. */
    private float height() {
        float a = data.height(cellX, cellZ);
        float d = data.height(cellX + 1, cellZ + 1);
        if (inX > inZ) {
            float b = data.height(cellX + 1, cellZ);
            riseX = b - a;
            riseZ = d - b;
        } else {
            float c = data.height(cellX, cellZ + 1);
            riseX = d - c;
            riseZ = c - a;
        }
        return a + riseX * inX + riseZ * inZ;
    }

    /** The ground's height, or NaN outside the terrain and over a hole. */
    public float heightAt(float x, float z) {
        return cell(x, z) ? origin.y + height() : Float.NaN;
    }

    /** The height of the highest terrain of a world at a place, or NaN where it has none (F3-120). */
    public static float heightIn(World world, float x, float z) {
        TerrainSystem system = world.system(TerrainSystem.class);
        float out = Float.NaN;
        for (int i = 0; system != null && i < system.terrains.size(); i++) {
            float h = system.terrains.get(i).heightAt(x, z);
            if (Float.isNaN(out) || h > out) {
                out = h;
            }
        }
        return out;
    }

    /** Whether a world has a terrain. */
    public static boolean isIn(World world) {
        TerrainSystem system = world.system(TerrainSystem.class);
        return system != null && !system.terrains.isEmpty();
    }

    /** The way the ground faces, of length 1; straight up outside and over a hole. */
    public Vector3 normalAt(float x, float z, Vector3 out) {
        if (!cell(x, z)) {
            return out.set(0f, 1f, 0f);
        }
        height();
        return out.set(-riseX, spacing, -riseZ).nor();
    }

    /** How steep the ground is, in degrees; 0 outside and over a hole. */
    public float slopeAt(float x, float z) {
        if (!cell(x, z)) {
            return 0f;
        }
        height();
        return (float) Math.toDegrees(Math.atan(Math.sqrt(riseX * riseX + riseZ * riseZ) / spacing));
    }

    /**
     * The layer seen most at a place, by its number from 0, with what steep places take; -1 outside and over a hole.
     * For the sound and dust of a step.
     */
    public int layerAt(float x, float z) {
        if (!cell(x, z)) {
            return -1;
        }
        if (style.steep >= 0) {
            height();
            double slope = Math.toDegrees(Math.atan(Math.sqrt(riseX * riseX + riseZ * riseZ) / spacing));
            if (slope > (style.steepFrom + style.steepTo) / 2f) {
                return style.steep;
            }
        }
        return layer(cellX + Math.round(inX), cellZ + Math.round(inZ));
    }

    // ---- Water ----

    private List<TerrainLake> lakes() {
        if (lakes == null) {
            lakes = new ArrayList<>();
            for (TerrainStyle.Water water : style.waters) {
                lakes.add(new TerrainLake(data, water));
            }
            lakesShown = false;
        }
        return lakes;
    }

    private void lakesChanged() {
        if (!style.waters.isEmpty() || lakes != null && !lakes.isEmpty()) {
            lakes = null;
            lakeVersion++;
        }
    }

    /**
     * The height of the water over a place, the highest where there are several (F3-115); NaN where it is dry. Ground
     * that rises out of a lake is dry.
     */
    public float waterAt(float x, float z) {
        int water = waterOf(x, z);
        return water < 0 ? Float.NaN : origin.y + style.waters.get(water).height;
    }

    /** Which water {@link #waterAt} found, by its number from 0 in the settings; -1 where it is dry. */
    public int waterOf(float x, float z) {
        if (style.waters.isEmpty()) {
            return -1;
        }
        float ground = heightAt(x, z);
        int cx = Math.min(data.cellsX() - 1, (int) Math.floor((x - origin.x) / spacing));
        int cz = Math.min(data.cellsZ() - 1, (int) Math.floor((z - origin.z) / spacing));
        int best = -1;
        List<TerrainLake> all = lakes();
        for (int i = 0; i < all.size(); i++) {
            float level = all.get(i).says.height;
            if (all.get(i).has(cx, cz) && !(ground >= origin.y + level)
                    && (best < 0 || level > all.get(best).says.height)) {
                best = i;
            }
        }
        return best;
    }

    /** How many waters it has, up to 16. */
    public int waters() {
        return style.waters.size();
    }

    /** What is wrong with where a water stands, for an editor: that it is dry or runs out at the edge; else null. */
    public String waterProblem(int water) {
        TerrainLake lake = lakes().get(water);
        return lake.isEmpty() ? "the ground is higher than this water" : lake.open
                ? "it has no shore at the edge of the terrain" : null;
    }

    /** The words of the waters for navmeshes, one for each. */
    public List<String> waterNavs() {
        List<String> out = new ArrayList<>();
        style.waters.forEach(water -> out.add(water.nav));
        return out;
    }

    /**
     * What a cell is for navmeshes because of its water: null if it is dry or only wet, {@code block} where the water
     * is deeper than its settings let anybody wade, and else the water's word.
     */
    public String cellWater(int cellX, int cellZ) {
        if (style.waters.isEmpty()) {
            return null;
        }
        TerrainLake best = null;
        for (TerrainLake lake : lakes()) {
            if (lake.has(cellX, cellZ) && (best == null || lake.says.height > best.says.height)) {
                best = lake;
            }
        }
        if (best == null) {
            return null;
        }
        float depth = best.says.height - (data.height(cellX, cellZ) + data.height(cellX + 1, cellZ + 1)) / 2f;
        return depth < 0.05f ? null : depth > best.says.deep ? "block" : best.says.nav;
    }

    private void showLakes() {
        clearLakes();
        for (TerrainLake lake : lakes()) {
            if (lake.isEmpty()) {
                continue;
            }
            float half = Math.max(0.05f, (lake.says.height - lake.lowest) / 2f + 0.5f);   // into the ground
            String look = lake.says.material;
            if (look == null) {
                if (lakeMaterial == null) {
                    do {
                        lakeMaterial = "terrain/" + id + "/water " + names++;
                    } while (assets.contains(lakeMaterial));
                    assets.createMaterial(lakeMaterial, TerrainStyle.waterMaterial());
                }
                look = lakeMaterial;
            }
            boolean first = true;
            for (MeshData surface : lake.surface(spacing, half)) {
                String name;
                do {
                    name = "terrain/" + id + "/" + names++;
                } while (assets.contains(name));
                assets.createModel(name, surface);
                lakeModels.add(name);
                int entity = world.create();
                Transform t = new Transform();
                t.teleport(origin.x + (lake.x0 + lake.width / 2f) * spacing, origin.y + lake.says.height - half,
                        origin.z + (lake.z0 + lake.depth / 2f) * spacing);
                world.add(entity, t);
                world.add(entity, new TerrainSystem.ChunkMark());
                Model model = new Model(name);
                model.material = look;
                world.add(entity, model);
                made.made(entity, "water " + lakeEntities.size);
                lakeEntities.add(entity);
                if (first && registry != null) {
                    Vector3 size = new Vector3(lake.width * spacing / 2f, half, lake.depth * spacing / 2f);
                    for (String word : registry.levelWords()) {
                        registry.levelWord(word).applyWater(world, entity, size, lake.cells, lake.width,
                                lake.says.deep);
                    }
                }
                first = false;
            }
        }
        lakesShown = true;
    }

    private void clearLakes() {
        for (int i = 0; i < lakeEntities.size; i++) {
            if (world.isAlive(lakeEntities.get(i))) {
                world.destroy(lakeEntities.get(i));
            }
        }
        lakeEntities.clear();
        for (String model : lakeModels) {
            if (assets.contains(model)) {
                assets.unload(model);
            }
        }
        lakeModels.clear();
        lakesShown = false;
    }

    /** The colour of the ground in linear light where it has one and no texture. */
    boolean groundColour(float x, float z, Color out) {
        int layer = layerAt(x, z);
        if (layer < 0 || style.layers.get(layer).texture != null) {
            return false;
        }
        out.set(style.layers.get(layer).ground());
        return true;
    }

    private int layer(int x, int z) {
        int best = 0;
        for (int i = 1; i < style.layers.size(); i++) {
            if (data.weight(x, z, i) > data.weight(x, z, best)) {
                best = i;
            }
        }
        return best;
    }

    /** How many layers it has, 1 to 4. */
    public int layers() {
        return style.layers.size();
    }

    /** The name of a layer; null for -1. */
    public String layerName(int layer) {
        return layer < 0 ? null : style.layers.get(layer).name;
    }

    /** What the settings call the sound of a step on a layer; null if they do not, and for -1. */
    public String layerStep(int layer) {
        return layer < 0 ? null : style.layers.get(layer).step;
    }

    /** What a layer is for navmeshes: {@code walk}, {@code block} or an area's name. */
    public String layerNav(int layer) {
        return style.layers.get(layer).nav;
    }

    /** The colour of a layer, which goes over its texture; as the settings give it, not in linear light. */
    public Color layerColor(int layer, Color out) {
        return Color.valueOf(style.layers.get(layer).color, out);
    }

    /** The texture asset of a layer, or null. */
    public String layerTexture(int layer) {
        return style.layers.get(layer).texture;
    }

    /**
     * Where a ray meets the ground first, from above or below.
     *
     * @param direction of any length but 0
     * @param out the place, if it does
     */
    public boolean raycast(Vector3 from, Vector3 direction, float maxDistance, Vector3 out) {
        float length = direction.len();
        if (!(length > 0f)) {
            throw new IllegalArgumentException("A ray needs a direction (was " + direction + ")");
        }
        // in cells: x and z as samples, y in metres over the origin, t in metres along the ray
        double ox = (from.x - origin.x) / spacing;
        double oy = from.y - origin.y;
        double oz = (from.z - origin.z) / spacing;
        double dx = direction.x / length / spacing;
        double dy = direction.y / length;
        double dz = direction.z / length / spacing;
        double t0 = 0;
        double t1 = maxDistance;
        for (int axis = 0; axis < 3; axis++) {
            double o = axis == 0 ? ox : axis == 1 ? oz : oy;
            double d = axis == 0 ? dx : axis == 1 ? dz : dy;
            double least = axis == 2 ? data.low() - 0.01 : 0;
            double most = axis == 0 ? data.cellsX() : axis == 1 ? data.cellsZ() : data.high() + 0.01;
            if (Math.abs(d) < 1e-12) {
                if (o < least || o > most) {
                    return false;
                }
                continue;
            }
            double a = (least - o) / d;
            double b = (most - o) / d;
            t0 = Math.max(t0, Math.min(a, b));
            t1 = Math.min(t1, Math.max(a, b));
        }
        if (t0 > t1) {
            return false;
        }
        int x = Math.min(data.cellsX() - 1, Math.max(0, (int) Math.floor(ox + dx * t0)));
        int z = Math.min(data.cellsZ() - 1, Math.max(0, (int) Math.floor(oz + dz * t0)));
        int stepX = dx > 0 ? 1 : -1;
        int stepZ = dz > 0 ? 1 : -1;
        double nextX = Math.abs(dx) < 1e-12 ? Double.MAX_VALUE : (x + (dx > 0 ? 1 : 0) - ox) / dx;
        double nextZ = Math.abs(dz) < 1e-12 ? Double.MAX_VALUE : (z + (dz > 0 ? 1 : 0) - oz) / dz;
        double t = t0;
        while (true) {
            double end = Math.min(t1, Math.min(nextX, nextZ));
            double hit = meet(x, z, ox, oy, oz, dx, dy, dz, t, end);
            if (hit >= 0) {
                out.set(direction).scl((float) hit / length).add(from);
                return true;
            }
            if (end >= t1) {
                return false;
            }
            t = end;
            if (nextX <= nextZ) {
                x += stepX;
                nextX += stepX / dx;
            } else {
                z += stepZ;
                nextZ += stepZ / dz;
            }
            if (x < 0 || z < 0 || x >= data.cellsX() || z >= data.cellsZ()) {
                return false;
            }
        }
    }

    /** Where a ray meets one of a cell's triangles between {@code t} and {@code end}, or -1. */
    private double meet(int x, int z, double ox, double oy, double oz, double dx, double dy, double dz, double t,
            double end) {
        float a = data.height(x, z);
        float b = data.height(x + 1, z);
        float c = data.height(x, z + 1);
        float d = data.height(x + 1, z + 1);
        double y0 = oy + dy * t;
        double y1 = oy + dy * end;
        if (Math.min(y0, y1) > Math.max(Math.max(a, b), Math.max(c, d)) + 1e-4
                || Math.max(y0, y1) < Math.min(Math.min(a, b), Math.min(c, d)) - 1e-4
                || data.hole(x, z) || data.hole(x + 1, z + 1)) {
            return -1;
        }
        double best = -1;
        for (int k = 0; k < 2; k++) {
            boolean near = k == 0;
            if (near ? data.hole(x + 1, z) : data.hole(x, z + 1)) {
                continue;
            }
            double rx = near ? b - a : d - c;
            double rz = near ? d - b : c - a;
            // over the triangle's plane: oy + dy t - (a + rx (ox + dx t - x) + rz (oz + dz t - z)) = 0
            double over = oy - a - rx * (ox - x) - rz * (oz - z);
            double fall = dy - rx * dx - rz * dz;
            if (Math.abs(fall) < 1e-12) {
                continue;
            }
            double at = -over / fall;
            if (at < t - 1e-6 || at > end + 1e-6) {
                continue;
            }
            double side = ox + dx * at - x - (oz + dz * at - z);
            if (near ? side >= -1e-6 : side <= 1e-6) {
                best = best < 0 ? Math.max(0, at) : Math.min(best, at);
            }
        }
        return best;
    }

    /**
     * Writes the ground into a walk grid (F3-086): each cell's height where its middle is, and which steps to its
     * neighbours the agent can take. Cells outside and over holes are left as they are.
     */
    public void fillGrid(NavGrid grid, NavAgent agent) {
        grid.enableHeights();
        for (int z = 0; z < grid.depth(); z++) {
            for (int x = 0; x < grid.width(); x++) {
                float h = heightAt(grid.centerX(x), grid.centerZ(z));
                if (!Float.isNaN(h)) {
                    grid.setHeight(x, z, h);
                }
            }
        }
        grid.openByHeights(agent, 0, 0, grid.width(), grid.depth());
    }

    // ---- Drawing and solids ----

    /**
     * Places the terrain in a world. Its entities come with {@link #update}. The level loader calls it for a map's own.
     *
     * @param registry of the game, whose level words make the ground solid for other modules; or null
     * @param made is told every entity made; or null
     * @throws IllegalStateException if it is placed already
     */
    public void place(World world, ComponentRegistry registry, Made made) {
        if (this.world != null) {
            throw new IllegalStateException("The terrain '" + id + "' is placed already");
        }
        this.world = Objects.requireNonNull(world, "world");
        this.registry = registry;
        this.made = made == null ? this.made : made;
        system = TerrainSystem.of(world);
        system.terrains.add(this);
        plants.place(world, registry, this.made);
        look();
    }

    /** Makes the material, and textures that repeat and are smooth far away. */
    private void look() {
        String old = material;
        do {
            material = "terrain/" + id + "/look " + names++;
        } while (assets.contains(material));
        assets.createMaterial(material, style.material(guideLines, guideSteep));
        for (Chunk chunk : chunks) {
            Model model = world.isAlive(chunk.entity) ? world.get(chunk.entity, Model.class) : null;
            if (model != null) {
                model.material = material;
            }
        }
        if (old != null) {
            assets.unload(old);
        }
        for (TerrainStyle.Layer layer : style.layers) {
            if (layer.texture != null && Gdx.gl30 != null) {
                repeat(assets.get(layer.texture, Texture.class));
            }
        }
    }

    private static void repeat(Texture texture) {
        TextureData was = texture.getTextureData();
        if (!was.useMipMaps() && was instanceof FileTextureData file) {   // so that it also comes back with them
            texture.load(new FileTextureData(file.getFileHandle(), null, file.getFormat(), true));
        }
        texture.setWrap(Texture.TextureWrap.Repeat, Texture.TextureWrap.Repeat);
        texture.setFilter(texture.getTextureData().useMipMaps() ? Texture.TextureFilter.MipMapLinearLinear
                : Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
    }

    /**
     * Draws help for an editor over the ground, on computers only.
     *
     * @param lines metres between lines of equal height, 0 for none
     * @param steep degrees from which the ground is coloured as too steep, 0 for none
     */
    public void guides(float lines, float steep) {
        if (lines != guideLines || steep != guideSteep) {
            guideLines = lines;
            guideSteep = steep;
            if (world != null) {
                look();
            }
        }
    }

    /**
     * Shows other settings, for an editor.
     *
     * @return false, with the reasons added, if they are no terrain's; it looks as before then
     */
    public boolean settings(JsonValue settings, List<String> problems) {
        TerrainStyle next = TerrainStyle.read(assets, id, settings, problems);
        if (next == null) {
            return false;
        }
        lakesChanged();
        style = next;
        lakesChanged();
        plants.style(next);
        if (world != null) {
            look();
        }
        return true;
    }

    /**
     * Shows other plants, for an editor. Outside the rectangle, in the world, they are as before.
     *
     * @param next of the terrain's size
     */
    public void changePlants(TerrainPlantData next, float minX, float minZ, float maxX, float maxZ) {
        plants.data(style, next, minX - origin.x, minZ - origin.z, maxX - origin.x, maxZ - origin.z);
    }

    /**
     * Says that samples of {@link #data} were changed: the chunks they touch are drawn anew by the next
     * {@link #update}.
     *
     * @param solid whether to make them solid anew too, which takes longer; an editor does it when a stroke ends
     */
    public void changed(int minX, int minZ, int maxX, int maxZ, boolean solid) {
        for (Chunk chunk : chunks) {   // a sample beyond the edge turns the edge's normals
            if (maxX >= chunk.x * CHUNK - 1 && minX <= (chunk.x + 1) * CHUNK + 1 && maxZ >= chunk.z * CHUNK - 1
                    && minZ <= (chunk.z + 1) * CHUNK + 1) {
                chunk.looks = true;
                chunk.solid |= solid;
            }
        }
        lakesChanged();
        plants.groundChanged((minX - 1) * spacing, (minZ - 1) * spacing, (maxX + 1) * spacing, (maxZ + 1) * spacing);
    }

    /** Moves its middle elsewhere, for an editor; what is solid follows with the next {@link #update}. */
    public void moveTo(Vector3 position) {
        origin.set(position).sub(sizeX() / 2f, 0f, sizeZ() / 2f);
        lakesChanged();
        plants.groundChanged(0f, 0f, sizeX(), sizeZ());
        for (Chunk chunk : chunks) {
            chunk.solid = true;
            if (world != null && world.isAlive(chunk.entity)) {
                world.get(chunk.entity, Transform.class).teleport(origin.x + chunk.x * CHUNK * spacing, origin.y,
                        origin.z + chunk.z * CHUNK * spacing);
            }
        }
    }

    /** How many chunks {@link #update} has still to make or change. */
    public int waiting() {
        int count = 0;
        for (Chunk chunk : chunks) {
            count += chunk.looks || chunk.solid ? 1 : 0;
        }
        return count + plants.waiting() + (lakesWait() ? 1 : 0);
    }

    private boolean lakesWait() {
        return !(lakesShown && lakes != null) && !(style.waters.isEmpty() && lakeEntities.isEmpty());
    }

    /**
     * Makes and changes chunks: at least one, and more until the deadline. Costs next to nothing without changes; a
     * game that never changes its ground need not call it.
     *
     * @param untilNanos the {@link System#nanoTime()} after which no further chunk is begun, or
     *     {@link Long#MAX_VALUE}
     * @return whether chunks are left for the next call
     */
    public boolean update(long untilNanos) {
        if (world == null) {
            return false;
        }
        if (reloads != assets.generation()) {
            reloads = assets.generation();
            look();
        }
        for (Chunk chunk : chunks) {
            if (chunk.looks || chunk.solid) {
                build(chunk);
                if (untilNanos != Long.MAX_VALUE && System.nanoTime() - untilNanos >= 0L) {
                    return waiting() > 0;
                }
            }
        }
        while (plants.makeOne()) {
            if (untilNanos != Long.MAX_VALUE && System.nanoTime() - untilNanos >= 0L) {
                return waiting() > 0;
            }
        }
        if (lakesWait()) {
            showLakes();
        }
        return false;
    }

    private void build(Chunk chunk) {
        if (chunk.entity == World.NONE || !world.isAlive(chunk.entity)) {
            chunk.entity = world.create();
            chunk.looks = true;
            chunk.solid = true;
            Transform t = new Transform();
            t.teleport(origin.x + chunk.x * CHUNK * spacing, origin.y, origin.z + chunk.z * CHUNK * spacing);
            world.add(chunk.entity, t);
            world.add(chunk.entity, new TerrainSystem.ChunkMark());
            made.made(chunk.entity, chunk.x + "," + chunk.z);
        }
        if (chunk.looks) {
            draw(chunk);
            chunk.looks = false;
        }
        if (chunk.solid) {
            chunk.version++;
            chunk.solid = false;
            if (registry != null && !registry.levelWords().isEmpty()) {
                float[] heights = new float[SIDE * SIDE];
                for (int i = 0; i < heights.length; i++) {   // from the entity, not from the world's zero
                    int x = chunk.x * CHUNK + i % SIDE;
                    int z = chunk.z * CHUNK + i / SIDE;
                    heights[i] = data.hole(x, z) ? Float.NaN : data.height(x, z);
                }
                for (String word : registry.levelWords()) {
                    registry.levelWord(word).applyHeights(world, chunk.entity, heights, SIDE, spacing);
                }
            }
        }
    }

    private void draw(Chunk chunk) {
        if (mesh == null) {
            mesh = new MeshData(SIDE * SIDE, CHUNK * CHUNK * 6, false);
        }
        fill(chunk);
        if (chunk.model != null && assets.contains(chunk.model)) {
            if (chunk.indices == mesh.indexCount) {
                assets.updateModel(chunk.model, mesh);
            } else {
                assets.unload(chunk.model);
                chunk.model = null;
            }
        }
        if (mesh.indexCount == 0) {
            world.remove(chunk.entity, Model.class);
            return;
        }
        if (chunk.model == null || !assets.contains(chunk.model)) {
            do {
                chunk.model = "terrain/" + id + "/" + names++;
            } while (assets.contains(chunk.model));
            assets.createModel(chunk.model, mesh);
            chunk.indices = mesh.indexCount;
        }
        Model model = new Model(chunk.model);   // a new one, whose bounds fit
        model.material = material;
        world.remove(chunk.entity, Model.class);
        world.add(chunk.entity, model);
    }

    private void fill(Chunk chunk) {
        int x0 = chunk.x * CHUNK;
        int z0 = chunk.z * CHUNK;
        float[] p = mesh.positions;
        float[] n = mesh.normals;
        float[] c = mesh.colours;
        int v = 0;
        for (int j = 0; j < SIDE; j++) {
            for (int i = 0; i < SIDE; i++, v++) {
                int x = x0 + i;
                int z = z0 + j;
                p[v * 3] = i * spacing;
                p[v * 3 + 1] = data.near(x, z);
                p[v * 3 + 2] = j * spacing;
                float nx = near(x - 1, z) - near(x + 1, z);
                float nz = near(x, z - 1) - near(x, z + 1);
                float ny = 2f * spacing;
                float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                n[v * 3] = nx / length;
                n[v * 3 + 1] = ny / length;
                n[v * 3 + 2] = nz / length;
                for (int l = 0; l < TerrainData.LAYERS; l++) {
                    c[v * 4 + l] = data.weight(x, z, l) / 255f;
                }
            }
        }
        int count = 0;
        for (int j = 0; j < CHUNK; j++) {
            for (int i = 0; i < CHUNK; i++) {
                int x = x0 + i;
                int z = z0 + j;
                if (data.hole(x, z) || data.hole(x + 1, z + 1)) {
                    continue;
                }
                int a = j * SIDE + i;
                if (!data.hole(x, z + 1)) {
                    count = triangle(count, a, a + SIDE, a + SIDE + 1);
                }
                if (!data.hole(x + 1, z)) {
                    count = triangle(count, a, a + SIDE + 1, a + 1);
                }
            }
        }
        mesh.indexCount = count;
    }

    private int triangle(int at, int a, int b, int c) {
        mesh.indices[at] = (short) a;
        mesh.indices[at + 1] = (short) b;
        mesh.indices[at + 2] = (short) c;
        return at + 3;
    }

    /**
     * Copies heights in the world, row by row along X, NaN for a missing sample, for physics and navmeshes.
     *
     * @param x the first sample; as {@code z}
     * @param width samples along X; as {@code depth} along Z
     */
    public void copyHeights(int x, int z, int width, int depth, float[] out) {
        for (int j = 0; j < depth; j++) {
            for (int i = 0; i < width; i++) {
                out[j * width + i] = data.hole(x + i, z + j) ? Float.NaN : origin.y + data.height(x + i, z + j);
            }
        }
    }

    /** The layer seen most in a cell, by its number, for navmeshes; steep places do not count. */
    public int cellLayer(int cellX, int cellZ) {
        return layer(cellX, cellZ);
    }

    /** A number that changes when the solid ground of this rectangle does. */
    public int version(float minX, float minZ, float maxX, float maxZ) {
        int sum = lakeVersion + plants.version(minX, minZ, maxX, maxZ);
        float side = CHUNK * spacing;
        for (Chunk chunk : chunks) {
            float x = origin.x + chunk.x * side;
            float z = origin.z + chunk.z * side;
            if (x <= maxX && x + side >= minX && z <= maxZ && z + side >= minZ) {
                sum += chunk.version;
            }
        }
        return sum;
    }

    /**
     * Takes its entities out of the world and releases its models; it can still be asked. Also done when the level is
     * unloaded and when the scene ends.
     */
    public void release() {
        if (world == null) {
            return;
        }
        for (Chunk chunk : chunks) {
            world.destroy(chunk.entity);
            chunk.entity = World.NONE;
            if (chunk.model != null && assets.contains(chunk.model)) {   // else the assets are gone already
                assets.unload(chunk.model);
            }
            chunk.model = null;
            chunk.looks = true;
            chunk.solid = true;
        }
        plants.release();
        clearLakes();
        if (lakeMaterial != null && assets.contains(lakeMaterial)) {
            assets.unload(lakeMaterial);
        }
        lakeMaterial = null;
        if (assets.contains(material)) {
            assets.unload(material);
        }
        material = null;
        mesh = null;
        system.terrains.remove(this);
        system = null;
        world = null;
    }
}
