package dev.ember3d.terrain;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.MeshData;
import dev.ember3d.collision.Collider;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.GraphicsSettings;
import dev.ember3d.render.InstanceRecord;
import dev.ember3d.render.Material;
import dev.ember3d.render.Model;
import dev.ember3d.render.ModelInstances;
import dev.ember3d.render.Renderer;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The grass and trees of a terrain (F3-116), from {@link Terrain#plants()}. Trees come with the terrain; each is an
 * entity with a trunk that is solid for colliders, physics and navmeshes. Grass is only round the camera, and needs a
 * {@link TerrainPlantSystem} in the world.
 *
 * <pre>{@code
 * TerrainPlants plants = level.terrain().plants();
 * near.clear();
 * plants.treesNear(axe.x, axe.z, 1.5f, near);
 * if (near.size > 0) {
 *     plants.treePosition(near.first(), at);
 *     plants.removeTree(near.first());               // spawn a trunk that falls at `at`; save the number
 * }
 * }</pre>
 *
 * <p>A tree's number stays the same as long as the terrain's files do. Render thread.
 */
@PublicApi
public final class TerrainPlants {

    /** Metres along a square of trees, and along one of grass. */
    private static final int WOOD = 32;
    private static final int TURF = 16;
    private static final float SINK = 0.03f;

    /** On each tree's entity. */
    static final class TreeMark {
        int tree;
    }

    /** A square of grass near the camera. */
    private static final class Turf {
        int x;
        int z;
        boolean used;
        boolean stale;
        int[] entities = new int[0];
        Transform[] places = new Transform[0];   // kept: a new entity has its components only after the systems
        ModelInstances[] instances = new ModelInstances[0];
    }

    private final Terrain land;
    private final Assets assets;
    private TerrainPlantData data;
    private String growing;                     // what the settings say about both
    private List<TerrainStyle.Grass> grass;
    private List<TerrainStyle.Tree> trees;

    // trees, by their squares
    private int across;
    private int[] first = {0};
    private int[] kind = new int[0];            // of a tree's number; -1 for one that the settings do not know
    private float[] place = new float[0];       // x and z from the middle, turn, size
    private boolean[] gone = new boolean[0];
    private int[] entities = new int[0];
    private TreeMark[] marks = new TreeMark[0];   // of the trees that are made, also in the frame they are made in
    private boolean[] made = new boolean[0];    // of a square
    private int[] versions = new int[0];
    private int left;                           // squares that are not made

    private World world;
    private ComponentRegistry registry;
    private Terrain.Made tell = (entity, name) -> { };

    // grass
    private final List<Turf> turfs = new ArrayList<>();
    private final List<String> own = new ArrayList<>();   // assets made here
    private String[] models = new String[0];
    private String[] materials = new String[0];
    private Object level;
    private float share = -1f;
    private int most;
    private float end;
    private int look;       // where the far models are looked at
    private int blades;
    private int names;

    TerrainPlants(Terrain land, Assets assets, TerrainStyle style, TerrainPlantData data) {
        this.land = land;
        this.assets = assets;
        put(style, data);
    }

    private void put(TerrainStyle style, TerrainPlantData data) {
        this.data = data;
        growing = style.growing;
        grass = style.grass;
        trees = style.trees;
        across = (int) Math.ceil(land.sizeX() / WOOD);
        int squares = across * (int) Math.ceil(land.sizeZ() / WOOD);
        int count = data == null ? 0 : data.trees();
        first = new int[squares + 1];
        int[] in = new int[count];
        for (int i = 0; i < count; i++) {
            in[i] = square(data.treeX(i), data.treeZ(i));
            if (in[i] >= 0) {
                first[in[i] + 1]++;
            }
        }
        for (int i = 0; i < squares; i++) {
            first[i + 1] += first[i];
        }
        int all = first[squares];
        kind = new int[all];
        place = new float[all * 4];
        gone = new boolean[all];
        entities = new int[all];
        marks = new TreeMark[all];
        int[] next = first.clone();
        for (int i = 0; i < count; i++) {
            if (in[i] >= 0) {
                int at = next[in[i]]++;
                kind[at] = kindOf(data.treeKind(i));
                place[at * 4] = data.treeX(i);
                place[at * 4 + 1] = data.treeZ(i);
                place[at * 4 + 2] = data.treeTurn(i);
                place[at * 4 + 3] = data.treeSize(i);
                gone[at] = kind[at] < 0;
            }
        }
        Arrays.fill(entities, World.NONE);
        made = new boolean[squares];
        versions = new int[squares];
        left = squares;
        for (int i = 0; i < squares; i++) {
            if (first[i] == first[i + 1]) {
                made[i] = true;
                left--;
            }
        }
    }

    private int kindOf(String name) {
        for (int i = 0; i < trees.size(); i++) {
            if (trees.get(i).name.equals(name)) {
                return i;
            }
        }
        return -1;
    }

    /** The square of a place from the middle, or -1. */
    private int square(float x, float z) {
        float fx = x + land.sizeX() / 2f;
        float fz = z + land.sizeZ() / 2f;
        return fx < 0f || fz < 0f || fx > land.sizeX() || fz > land.sizeZ() ? -1
                : Math.min(first.length - 2, Math.min(across - 1, (int) (fx / WOOD)) + (int) (fz / WOOD) * across);
    }

    private float midX() {
        return land.origin.x + land.sizeX() / 2f;
    }

    private float midZ() {
        return land.origin.z + land.sizeZ() / 2f;
    }

    // ---- Asking ----

    /** The highest number of a tree and one; those that were cut down are counted. */
    public int trees() {
        return kind.length;
    }

    /** Whether a tree still stands. */
    public boolean hasTree(int tree) {
        return tree >= 0 && tree < kind.length && !gone[tree];
    }

    /**
     * Adds the numbers of the trees whose middle is this near, in no order. Makes no garbage once {@code out} is large
     * enough.
     *
     * @return how many
     */
    public int treesNear(float x, float z, float radius, IntArray out) {
        float mx = x - midX();
        float mz = z - midZ();
        float fx = mx + land.sizeX() / 2f;
        float fz = mz + land.sizeZ() / 2f;
        int x0 = Math.max(0, (int) Math.floor((fx - radius) / WOOD));
        int z0 = Math.max(0, (int) Math.floor((fz - radius) / WOOD));
        int x1 = Math.min(across - 1, (int) Math.floor((fx + radius) / WOOD));
        int z1 = Math.min((first.length - 1) / across - 1, (int) Math.floor((fz + radius) / WOOD));
        int count = 0;
        for (int sz = z0; sz <= z1; sz++) {
            for (int sx = x0; sx <= x1; sx++) {
                int square = sz * across + sx;
                for (int i = first[square]; i < first[square + 1]; i++) {
                    float dx = place[i * 4] - mx;
                    float dz = place[i * 4 + 1] - mz;
                    if (!gone[i] && dx * dx + dz * dz <= radius * radius) {
                        out.add(i);
                        count++;
                    }
                }
            }
        }
        return count;
    }

    /** Where its trunk comes out of the ground. */
    public Vector3 treePosition(int tree, Vector3 out) {
        check(tree);
        float x = place[tree * 4] + midX();
        float z = place[tree * 4 + 1] + midZ();
        float y = land.heightAt(x, z);
        return out.set(x, Float.isNaN(y) ? land.origin.y : y, z);
    }

    /** Its name in the terrain's settings. */
    public String treeKind(int tree) {
        check(tree);
        return trees.get(kind[tree]).name;
    }

    /** 1 is the size of its model. */
    public float treeSize(int tree) {
        check(tree);
        return place[tree * 4 + 3];
    }

    /** How it is turned, in degrees. */
    public float treeTurn(int tree) {
        check(tree);
        return place[tree * 4 + 2];
    }

    /** Metres; 0 for a bush that is not solid. */
    public float trunkRadius(int tree) {
        check(tree);
        return trees.get(kind[tree]).trunk * place[tree * 4 + 3];
    }

    /** How high its trunk is solid. */
    public float trunkHeight(int tree) {
        check(tree);
        return trees.get(kind[tree]).height * place[tree * 4 + 3];
    }

    /** The tree an entity is, for what a ray or a body has hit; -1 for anything else. */
    public int treeOf(int entity) {
        TreeMark mark = world == null || !world.isAlive(entity) ? null : world.get(entity, TreeMark.class);
        return mark == null ? -1 : mark.tree;
    }

    /**
     * Takes a tree away, as when it is cut down. The terrain's files do not change: a game keeps the number in its
     * saves, and calls this again after loading.
     */
    public void removeTree(int tree) {
        check(tree);
        gone[tree] = true;
        versions[squareOf(tree)]++;
        if (world != null && entities[tree] != World.NONE && world.isAlive(entities[tree])) {
            world.destroy(entities[tree]);
        }
        entities[tree] = World.NONE;
    }

    private int squareOf(int tree) {
        int at = Arrays.binarySearch(first, tree);
        if (at < 0) {
            return -at - 2;
        }
        while (first[at + 1] == tree) {   // empty squares begin at the same number
            at++;
        }
        return at;
    }

    private void check(int tree) {
        if (!hasTree(tree)) {
            throw new IllegalArgumentException(tree < 0 || tree >= kind.length ? "There is no tree " + tree + "; "
                    + "there are " + kind.length : "Tree " + tree + " was removed");
        }
    }

    /** How many tufts of grass are there now, for tools. */
    public int tufts() {
        return blades;
    }

    /** Changes with the trees that touch a rectangle in the world. */
    int version(float minX, float minZ, float maxX, float maxZ) {
        int sum = 0;
        for (int i = 0; i < versions.length; i++) {
            float x = land.origin.x + i % across * WOOD;
            float z = land.origin.z + i / across * WOOD;
            if (x <= maxX && x + WOOD >= minX && z <= maxZ && z + WOOD >= minZ) {
                sum += versions[i];
            }
        }
        return sum;
    }

    // ---- Trees in the world ----

    void place(World world, ComponentRegistry registry, Terrain.Made tell) {
        this.world = world;
        this.registry = registry;
        this.tell = tell;
    }

    int waiting() {
        return left;
    }

    /** Makes the trees of a square; whether there was one to make. */
    boolean makeOne() {
        for (int i = 0; left > 0 && i < made.length; i++) {
            if (!made[i]) {
                made[i] = true;
                left--;
                versions[i]++;
                for (int tree = first[i]; tree < first[i + 1]; tree++) {
                    if (!gone[tree]) {
                        make(tree);
                    }
                }
                return true;
            }
        }
        return false;
    }

    private void make(int tree) {
        TerrainStyle.Tree its = trees.get(kind[tree]);
        float x = place[tree * 4] + midX();
        float z = place[tree * 4 + 1] + midZ();
        float y = land.heightAt(x, z);
        if (Float.isNaN(y)) {
            return;   // over a hole
        }
        int entity = world.create();
        entities[tree] = entity;
        Transform t = new Transform();
        t.teleport(x, y - its.sink * place[tree * 4 + 3], z);
        t.rotation.setEulerAngles(place[tree * 4 + 2], 0f, 0f);
        t.scale.set(place[tree * 4 + 3], place[tree * 4 + 3], place[tree * 4 + 3]);
        t.skipInterpolation();
        world.add(entity, t);
        TreeMark mark = new TreeMark();
        mark.tree = tree;
        marks[tree] = mark;
        world.add(entity, mark);
        Model model = new Model(its.model);
        model.material = its.material;
        model.instanced = true;
        world.add(entity, model);
        if (its.trunk > 0f) {
            Collider c = new Collider();
            c.radius = its.trunk;
            c.minY = 0f;
            c.maxY = its.height * place[tree * 4 + 3];
            world.add(entity, c);
            if (registry != null) {
                for (String word : registry.levelWords()) {
                    registry.levelWord(word).applyTrunk(world, entity, its.trunk, its.height);
                }
            }
        }
        tell.made(entity, "tree " + tree);
    }

    private void unmake(int square) {
        for (int tree = first[square]; tree < first[square + 1]; tree++) {
            if (entities[tree] != World.NONE && world.isAlive(entities[tree])) {
                world.destroy(entities[tree]);
            }
            entities[tree] = World.NONE;
        }
        if (made[square] && first[square] < first[square + 1]) {
            made[square] = false;
            left++;
        }
    }

    /** The ground of a rectangle in metres from the corner has changed. */
    void groundChanged(float x0, float z0, float x1, float z1) {
        if (world == null) {
            return;
        }
        for (int i = 0; i < made.length; i++) {
            float x = i % across * WOOD;
            float z = i / across * WOOD;
            if (first[i] < first[i + 1] && x <= x1 && x + WOOD >= x0 && z <= z1 && z + WOOD >= z0) {
                unmake(i);
            }
        }
        stale(x0, z0, x1, z1);
    }

    private void stale(float x0, float z0, float x1, float z1) {
        for (Turf turf : turfs) {
            turf.stale |= turf.used && turf.x * TURF <= x1 && (turf.x + 1) * TURF >= x0 && turf.z * TURF <= z1
                    && (turf.z + 1) * TURF >= z0;
        }
    }

    /** Other settings, for an editor. */
    void style(TerrainStyle style) {
        stale(0f, 0f, land.sizeX(), land.sizeZ());   // it has the colour of the ground
        if (style.growing.equals(growing)) {
            return;
        }
        TerrainPlantData same = data;
        clear();
        put(style, same);
    }

    /** Other plants; where they are the same outside the rectangle, only what is in it is made anew. */
    void data(TerrainStyle style, TerrainPlantData next, float x0, float z0, float x1, float z1) {
        int[] wasFirst = first;
        int[] was = entities;
        TreeMark[] wasMarks = marks;
        boolean[] wasMade = made;
        int[] wasVersions = versions;
        if (world != null) {
            for (int i = 0; i < made.length; i++) {
                float x = i % across * WOOD;
                float z = i / across * WOOD;
                if (x <= x1 && x + WOOD >= x0 && z <= z1 && z + WOOD >= z0) {
                    unmake(i);
                }
            }
        }
        put(style, next);
        for (int i = 0; world != null && i < made.length; i++) {
            float x = i % across * WOOD;
            float z = i / across * WOOD;
            versions[i] = wasVersions[i];
            if (wasMade[i] && !(x <= x1 && x + WOOD >= x0 && z <= z1 && z + WOOD >= z0) && !made[i]) {
                made[i] = true;
                left--;
                for (int k = 0; k < first[i + 1] - first[i]; k++) {
                    int entity = was[wasFirst[i] + k];
                    entities[first[i] + k] = entity;
                    marks[first[i] + k] = wasMarks[wasFirst[i] + k];
                    if (marks[first[i] + k] != null) {
                        marks[first[i] + k].tree = first[i] + k;
                    }
                }
            }
        }
        stale(x0, z0, x1, z1);
    }

    // ---- Grass near the camera ----

    /** Makes and moves the grass round a place; at least one row of a square a call. */
    void show(Renderer renderer, Vector3 eye, float reach, long untilNanos) {
        if (world == null || data == null) {
            return;
        }
        GraphicsSettings g = renderer.graphics();
        if (level != g || share != g.grassDensity || most != g.grassKinds || end != (reach > 0f ? reach
                : g.grassFadeEnd)) {
            level = g;
            share = g.grassDensity;
            most = g.grassKinds;
            end = reach > 0f ? reach : g.grassFadeEnd;
            clearGrass();
        }
        farModels(eye);
        if (grass.isEmpty() || share <= 0f) {
            return;
        }
        if (models.length != grass.size()) {
            looks();
        }
        for (int i = 0; i < materials.length; i++) {
            Material material = materials[i] == null ? null : renderer.materials().get(materials[i]);
            if (material != null && material.has("fadeEnd") && material.getFloat("fadeEnd") != end) {
                material.set("fadeStart", end * 0.7f).set("fadeEnd", end);
            }
        }
        float ex = eye.x - land.origin.x;
        float ez = eye.z - land.origin.z;
        for (Turf turf : turfs) {   // farther than it will be needed again soon
            if (turf.used && away(turf.x, turf.z, ex, ez) > end + TURF) {
                hide(turf);
            }
        }
        do {
            if (sown == null || sown.stale) {
                sown = sown != null ? sown : stale();
                sown = sown != null ? sown : next(ex, ez);
                if (sown == null) {
                    return;
                }
                sown.stale = false;
                sowing.kind = 0;
                sowing.row = -1;
            }
            sow();
        } while (untilNanos == Long.MAX_VALUE || System.nanoTime() - untilNanos < 0L);
    }

    private Turf stale() {
        for (int i = 0; i < turfs.size(); i++) {
            if (turfs.get(i).used && turfs.get(i).stale) {
                return turfs.get(i);
            }
        }
        return null;
    }

    /** From a place to the nearest edge of a square. */
    private static float away(int x, int z, float ex, float ez) {
        float dx = Math.max(0f, Math.max(x * TURF - ex, ex - (x + 1) * TURF));
        float dz = Math.max(0f, Math.max(z * TURF - ez, ez - (z + 1) * TURF));
        return (float) Math.sqrt(dx * dx + dz * dz);
    }

    /** The nearest square that is missing, or null. */
    private Turf next(float ex, float ez) {
        int x0 = Math.max(0, (int) Math.floor((ex - end) / TURF));
        int z0 = Math.max(0, (int) Math.floor((ez - end) / TURF));
        int x1 = Math.min((data.width() - 1) / TURF, (int) Math.floor((ex + end) / TURF));
        int z1 = Math.min((data.depth() - 1) / TURF, (int) Math.floor((ez + end) / TURF));
        float best = end;
        int bx = -1;
        int bz = -1;
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) {
                float d = away(x, z, ex, ez);
                if (d < best && find(x, z) == null) {
                    best = d;
                    bx = x;
                    bz = z;
                }
            }
        }
        if (bx < 0) {
            return null;
        }
        Turf free = null;
        for (int i = 0; free == null && i < turfs.size(); i++) {
            free = turfs.get(i).used ? null : turfs.get(i);
        }
        if (free == null) {
            free = new Turf();
            turfs.add(free);
        }
        free.used = true;
        free.x = bx;
        free.z = bz;
        return free;
    }

    private Turf find(int x, int z) {
        for (int i = 0; i < turfs.size(); i++) {
            Turf turf = turfs.get(i);
            if (turf.used && turf.x == x && turf.z == z) {
                return turf;
            }
        }
        return null;
    }

    private void hide(Turf turf) {
        sown = sown == turf ? null : sown;
        turf.used = false;
        for (ModelInstances its : turf.instances) {
            if (its != null) {
                blades -= its.count();
                its.records(0);
                its.visible = false;
            }
        }
    }

    /** One row of one kind in the square that is being made; what stood there stays until its kind is ready. */
    private void sow() {
        Turf turf = sown;
        int kinds = Math.min(most, grass.size());
        if (turf.instances.length != kinds) {
            turf.instances = new ModelInstances[kinds];
            turf.entities = new int[kinds];
            turf.places = new Transform[kinds];
        }
        if (sowing.kind >= kinds) {
            sown = null;
            return;
        }
        int k = sowing.kind;
        if (sowing.row < 0) {
            sowing.begin(grass.get(k), data.grass(grass.get(k).name), turf.x * TURF, turf.z * TURF, share);
        }
        if (sowing.rows()) {
            return;
        }
        ModelInstances to = turf.instances[k];
        if (to == null && sowing.count > 0) {
            to = new ModelInstances();
            to.model = models[k];
            to.material = materials[k];
            turf.instances[k] = to;
            turf.entities[k] = world.create();
            turf.places[k] = new Transform();
            world.add(turf.entities[k], turf.places[k]);
            world.add(turf.entities[k], to);
            tell.made(turf.entities[k], "grass " + names++);
        }
        if (to != null) {
            blades += sowing.count - to.count();
            to.records(sowing.count);
            to.visible = sowing.count > 0;
            if (sowing.count > 0) {
                sowing.write(to);
                turf.places[k].teleport(land.origin.x + (turf.x + 0.5f) * TURF, sowing.base,
                        land.origin.z + (turf.z + 0.5f) * TURF);
                to.changed();
            }
        }
        sowing.kind++;
        sowing.row = -1;
        if (sowing.kind >= kinds) {
            sown = null;
        }
    }

    private Turf sown;       // the square that is being made, over several frames when it must
    private final Sowing sowing = new Sowing();

    /** Counts, or writes, all tufts of one kind in a square. */
    int place(TerrainStyle.Grass its, byte[] thick, int x0, int z0, float share, ModelInstances to) {
        Sowing all = new Sowing();
        all.begin(its, thick, x0, z0, share);
        while (all.rows()) {   // until the last
        }
        if (to != null) {
            to.records(all.count);
            all.write(to);
        }
        return all.count;
    }

    /**
     * The tufts of one kind in a square, found row by row. Whether and where one stands comes from its place, its kind
     * and its number alone, so all devices agree, and a smaller share leaves some of the same out.
     */
    private final class Sowing {
        private static final int EACH = 6;   // x, y, z, and the colour of the ground

        private int kind;
        private int row = -1;
        private int count;
        private float base;                  // the height in the middle
        private TerrainStyle.Grass its;
        private byte[] thick;
        private int x0;
        private int z0;
        private float share;
        private float low;
        private float high;
        private float[] at = new float[256 * EACH];
        private long[] chance = new long[256];
        private final Color tint = new Color();

        void begin(TerrainStyle.Grass its, byte[] thick, int x0, int z0, float share) {
            this.its = its;
            this.thick = thick;
            this.x0 = x0;
            this.z0 = z0;
            this.share = share;
            row = 0;
            count = 0;
            low = Float.MAX_VALUE;
            high = -Float.MAX_VALUE;
        }

        /** Looks through one more row; false when there is none. */
        boolean rows() {
            int z = z0 + row++;
            if (thick == null || z >= Math.min(data.depth(), z0 + TURF)) {
                base = (low + high) / 2f;
                return false;
            }
            int most = (int) Math.ceil(its.density);
            float part = its.density / most / 255f * share;
            int seed = its.name.hashCode();
            for (int x = x0; x < Math.min(data.width(), x0 + TURF); x++) {
                int here = thick[z * data.width() + x] & 0xff;
                for (int n = 0; here > 0 && n < most; n++) {
                    long h = mix(seed * 0x9E3779B97F4A7C15L + x * 0x632BE59BD9B4E019L + z * 0xD1B54A32D192ED03L + n);
                    if (part(h, 0) >= here * part) {
                        continue;
                    }
                    float wx = land.origin.x + x + part(h, 16);
                    float wz = land.origin.z + z + part(h, 32);
                    float y = land.heightAt(wx, wz);
                    if (!Float.isNaN(y) && land.slopeAt(wx, wz) <= its.slope
                            && (its.wet || land.waterOf(wx, wz) < 0)) {
                        add(wx, y, wz, h);
                    }
                }
            }
            return true;
        }

        private void add(float x, float y, float z, long h) {
            if (count == chance.length) {
                chance = Arrays.copyOf(chance, count * 2);
                at = Arrays.copyOf(at, count * 2 * EACH);
            }
            chance[count] = h;
            int i = count++ * EACH;
            at[i] = x;
            at[i + 1] = y;
            at[i + 2] = z;
            boolean has = land.groundColour(x, z, tint);
            at[i + 3] = has ? tint.r : -1f;
            at[i + 4] = tint.g;
            at[i + 5] = tint.b;
            low = Math.min(low, y);
            high = Math.max(high, y);
        }

        void write(ModelInstances to) {
            ByteBuffer out = to.records(count);
            low = Float.MAX_VALUE;
            high = -Float.MAX_VALUE;
            for (int n = 0; n < count; n++) {
                int i = n * EACH;
                float y = at[i + 1];
                if (Math.abs(y - base) > InstanceRecord.MAX_UP - 1f) {
                    y = base;   // under or over a cliff of 60 m: not seen
                }
                long more = mix(chance[n]);
                InstanceRecord.put(out, n, at[i] - land.origin.x - x0 - TURF / 2f, y - base - SINK,
                        at[i + 2] - land.origin.z - z0 - TURF / 2f, its.small + (its.large - its.small)
                                * part(more, 0), part(more, 16) * 360f,
                        its.tints[(int) (part(more, 32) * its.tints.length)], its.sway);
                if (at[i + 3] >= 0f) {
                    InstanceRecord.putRoot(out, n, at[i + 3], at[i + 4], at[i + 5]);
                }
                low = Math.min(low, y);
                high = Math.max(high, y);
            }
            float up = its.height * its.large * 1.5f;
            float half = TURF / 2f + up;
            to.bounds.min.set(-half, low - base - 0.5f, -half);
            to.bounds.max.set(half, high - base + up, half);
            to.bounds.set(to.bounds.min, to.bounds.max);
        }
    }

    /** SplitMix64. */
    private static long mix(long z) {
        z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
        z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
        return z ^ z >>> 31;
    }

    /** 16 bits of it, from 0 to below 1. */
    private static float part(long h, int from) {
        return (h >>> from & 0xffff) / 65_536f;
    }

    /** A few trees each call: the near and the far model. */
    private void farModels(Vector3 eye) {
        int count = Math.min(entities.length, 64 + entities.length / 30);
        for (int i = 0; i < count; i++) {
            look = look + 1 >= entities.length ? 0 : look + 1;
            if (entities[look] == World.NONE || trees.get(kind[look]).far == null) {
                continue;
            }
            TerrainStyle.Tree its = trees.get(kind[look]);
            float dx = place[look * 4] + midX() - eye.x;
            float dz = place[look * 4 + 1] + midZ() - eye.z;
            Model model = world.isAlive(entities[look]) ? world.get(entities[look], Model.class) : null;
            if (model != null) {
                boolean far = dx * dx + dz * dz > its.farFrom * its.farFrom * (model.asset.equals(its.far) ? 0.9f : 1f);
                model.asset = far ? its.far : its.model;
            }
        }
    }

    // ---- What grass looks like when its settings name nothing ----

    private void looks() {
        models = new String[grass.size()];
        materials = new String[grass.size()];
        for (int i = 0; i < models.length; i++) {
            TerrainStyle.Grass its = grass.get(i);
            models[i] = its.model;
            materials[i] = its.material;
            if (models[i] == null) {
                models[i] = name("tuft");
                assets.createModel(models[i], tuft(its.height));
            }
            if (materials[i] == null) {
                materials[i] = name("grass");
                assets.createMaterial(materials[i], material(its.color));
            }
        }
    }

    private String name(String what) {
        String name;
        do {
            name = "terrain/" + land.asset() + "/" + what + " " + names++;
        } while (assets.contains(name));
        own.add(name);
        return name;
    }

    /** Eight blades of three corners round a middle, bent outwards; red says how far up, for the wind. */
    static MeshData tuft(float height) {
        int count = 8;
        MeshData out = new MeshData(count * 3, count * 3, false);
        for (int i = 0; i < count; i++) {
            double a = i * 2.399963;   // the golden angle
            float c = (float) Math.cos(a);
            float s = (float) Math.sin(a);
            float from = height * (0.06f + 0.05f * (i % 3));
            float wide = height * 0.055f;
            float up = height * (0.7f + 0.3f * ((i * 5) % 8) / 7f);
            float lean = height * (0.2f + 0.12f * (i % 3));
            for (int k = 0; k < 3; k++) {
                int v = i * 3 + k;
                float side = k == 2 ? 0f : k == 0 ? -wide : wide;
                float away = k == 2 ? from + lean : from;
                out.positions[v * 3] = c * away - s * side;
                out.positions[v * 3 + 1] = k == 2 ? up : 0f;
                out.positions[v * 3 + 2] = s * away + c * side;
                out.normals[v * 3] = c * 0.5f;
                out.normals[v * 3 + 1] = 0.866f;
                out.normals[v * 3 + 2] = s * 0.5f;
                out.colours[v * 4] = k == 2 ? 1f : 0f;
                out.colours[v * 4 + 3] = 1f;
                out.indices[v] = (short) v;
            }
        }
        return out;
    }

    private static JsonValue material(String colour) {
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        out.addChild("version", new JsonValue(1));
        out.addChild("shader", new JsonValue("ember.grass"));
        out.addChild("cull", new JsonValue("none"));
        JsonValue params = new JsonValue(JsonValue.ValueType.object);
        Color c = Color.valueOf(colour);
        for (int i = 0; i < InstanceRecord.TINTS; i++) {
            float light = 0.86f + 0.04f * (i * 3 % 8);
            float warm = 0.94f + 0.02f * (i * 5 % 8);
            params.addChild("tint" + i, new JsonValue("#" + new Color(Math.min(1f, c.r * light * warm),
                    Math.min(1f, c.g * light), Math.min(1f, c.b * light), 1f).toString().substring(0, 6)));
        }
        out.addChild("params", params);
        return out;
    }

    private void clearGrass() {
        for (Turf turf : turfs) {
            for (int i = 0; i < turf.instances.length; i++) {
                if (turf.instances[i] != null && world.isAlive(turf.entities[i])) {
                    world.destroy(turf.entities[i]);
                }
            }
        }
        turfs.clear();
        sown = null;
        blades = 0;
        for (String name : own) {
            if (assets.contains(name)) {
                assets.unload(name);
            }
        }
        own.clear();
        models = new String[0];
        materials = new String[0];
    }

    /** Everything that is in the world goes; {@link #makeOne} brings the trees back. */
    void clear() {
        if (world == null) {
            return;
        }
        for (int i = 0; i < made.length; i++) {
            unmake(i);
        }
        clearGrass();
    }

    void release() {
        clear();
        world = null;
    }
}
