package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import dev.ember3d.render.InstanceRecord;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * The ground cover of a theme (F3-080), from a {@code cover/<id>.cover.json} file that the theme names in
 * {@code "grass"} or {@code "trees"}: kinds of grass, drawn as instanced tufts, and kinds of trees, each an entity.
 *
 * <pre>{@code
 * { "grass": [ { "kind": "tall", "model": "model.tuft-tall", "material": "material.grass", "density": 4,
 *                "meadow": 0.55, "slope": 30 },
 *              { "kind": "short", "model": "model.tuft-short", "material": "material.grass", "density": 6,
 *                "slope": 40, "tints": [0, 1, 2], "size": [0.8, 1.2] } ],
 *   "trees": [ { "kind": "broadleaf", "model": "model.tree-broadleaf", "trunk": "prefab.trunk-broadleaf",
 *                "spacing": 3.2, "jungle": 0.5, "slope": 30, "scale": [0.8, 1.3], "canopy": 2.5 },
 *              { "kind": "palm", "model": "model.tree-palm", "trunk": "prefab.trunk-palm", "nearWater": 4 } ] }
 * }</pre>
 *
 * A grass kind: {@code kind} (a name), {@code model}, {@code material} (its shader reads records, as
 * {@code ember.grass}), {@code density} (tufts per m², at most {@link #MAX_DENSITY}), {@code slope} (degrees, 40 by
 * default), {@code meadow} (0 to 1: only where the meadow noise is at least this, and there before the kinds without
 * one), {@code tints} (palette indices 0 to 7, all eight by default), {@code size} ([min, max], 0.5 to 1.5, [0.8, 1.2]
 * by default). No grass grows under water or on the path.
 * <p>
 * A tree kind: {@code kind}, {@code model}, {@code material} (optional), {@code trunk} (a prefab with the trunk's
 * static body; none for bushes), {@code spacing} (metres between trees of the kind, at least the lattice's
 * {@link CoverPlanner#TREE_LATTICE}), {@code jungle} (0 to 1: only where the jungle noise is at least this),
 * {@code nearWater} (metres: only this close to water), {@code slope} (degrees, 30 by default), {@code scale}
 * ([min, max], [0.8, 1.2] by default), {@code canopy} (the shade's radius on the ground in metres, 2.5 by default; 0
 * for none). Kinds are tried in order; the first that may grow at a lattice point decides it. Immutable.
 */
@PublicApi
public final class CoverRules {

    /** The current file version; files without one are read as this. */
    public static final int VERSION = 1;
    /** The most tufts per m² a kind may ask for: one at every point of the grass lattice. */
    public static final float MAX_DENSITY = 1f / (CoverPlanner.GRASS_LATTICE * CoverPlanner.GRASS_LATTICE);

    /** One kind of grass. */
    public record Grass(String kind, String model, String material, float density, float slope, float meadow,
            int[] tints, float sizeMin, float sizeMax) {
        public Grass {
            tints = tints.clone();
        }

        /** Whether the kind grows only in meadows. */
        public boolean meadowOnly() {
            return meadow >= 0f;
        }

        @Override
        public int[] tints() {
            return tints.clone();
        }

        int tint(int i) {
            return tints[i];
        }

        int tintCount() {
            return tints.length;
        }
    }

    /** One kind of tree. */
    public record Tree(String kind, String model, String material, String trunk, float spacing, float jungle,
            float nearWater, float slope, float scaleMin, float scaleMax, float canopy) {
    }

    private static final Set<String> FILE_FIELDS = Set.of("version", "grass", "trees");
    private static final Set<String> GRASS_FIELDS = Set.of("kind", "model", "material", "density", "slope", "meadow",
            "tints", "size");
    private static final Set<String> TREE_FIELDS = Set.of("kind", "model", "material", "trunk", "spacing", "jungle",
            "nearWater", "slope", "scale", "canopy");

    private final String source;
    private final List<Grass> grass;
    private final List<Tree> trees;

    private CoverRules(String source, List<Grass> grass, List<Tree> trees) {
        this.source = source;
        this.grass = List.copyOf(grass);
        this.trees = List.copyOf(trees);
    }

    /** Rules made in code, for tests and tools. */
    public static CoverRules of(String source, List<Grass> grass, List<Tree> trees) {
        return new CoverRules(Objects.requireNonNull(source, "source"), grass, trees);
    }

    /**
     * The grass of one file and the trees of another, as a theme names them; either may be null for none.
     */
    public static CoverRules combine(CoverRules grassFrom, CoverRules treesFrom) {
        String source = (grassFrom == null ? "-" : grassFrom.source) + " + " + (treesFrom == null ? "-"
                : treesFrom.source);
        return new CoverRules(source, grassFrom == null ? List.of() : grassFrom.grass,
                treesFrom == null ? List.of() : treesFrom.trees);
    }

    /**
     * Reads rules; every problem is listed.
     *
     * @param source names the file in messages
     * @throws ProcgenException if the file has mistakes
     */
    public static CoverRules parse(JsonValue json, String source) {
        Objects.requireNonNull(json, "json");
        Objects.requireNonNull(source, "source");
        List<String> problems = new ArrayList<>();
        for (JsonValue f = json.child; f != null; f = f.next) {
            if (!FILE_FIELDS.contains(f.name)) {
                problems.add(source + ": unknown field \"" + f.name + "\" (known: version, grass, trees)");
            }
        }
        int version = json.getInt("version", VERSION);
        if (version != VERSION) {
            problems.add(source + ": version " + version + " is not known (this engine reads " + VERSION + ")");
        }
        List<Grass> grass = new ArrayList<>();
        List<Tree> trees = new ArrayList<>();
        JsonValue g = json.get("grass");
        if (g != null && !g.isArray()) {
            problems.add(source + ": \"grass\" must be a list");
        } else if (g != null) {
            int i = 0;
            for (JsonValue e = g.child; e != null; e = e.next, i++) {
                Grass kind = grass(e, source + ": grass " + i, problems);
                if (kind != null) {
                    grass.add(kind);
                }
            }
        }
        JsonValue t = json.get("trees");
        if (t != null && !t.isArray()) {
            problems.add(source + ": \"trees\" must be a list");
        } else if (t != null) {
            int i = 0;
            for (JsonValue e = t.child; e != null; e = e.next, i++) {
                Tree kind = tree(e, source + ": tree " + i, problems);
                if (kind != null) {
                    trees.add(kind);
                }
            }
        }
        if (g == null && t == null) {
            problems.add(source + ": needs \"grass\" or \"trees\"");
        }
        if (!problems.isEmpty()) {
            throw new ProcgenException("Cover rules are invalid", problems);
        }
        return new CoverRules(source, grass, trees);
    }

    /** The file the rules came from, for messages. */
    public String source() {
        return source;
    }

    public List<Grass> grass() {
        return grass;
    }

    public List<Tree> trees() {
        return trees;
    }

    private static Grass grass(JsonValue e, String where, List<String> problems) {
        int before = problems.size();
        if (!known(e, GRASS_FIELDS, where, problems)) {
            return null;
        }
        String kind = required(e, "kind", where, problems);
        String model = required(e, "model", where, problems);
        String material = required(e, "material", where, problems);
        float density = e.getFloat("density", -1f);
        if (!(density > 0f && density <= MAX_DENSITY)) {
            problems.add(where + ": density must be over 0 and at most " + fmt(MAX_DENSITY) + " tufts per m² (was "
                    + (e.has("density") ? fmt(density) : "missing") + ")");
        }
        float slope = slope(e, 40f, where, problems);
        float meadow = unit(e, "meadow", where, problems);
        int[] tints;
        JsonValue list = e.get("tints");
        if (list == null) {
            tints = new int[InstanceRecord.TINTS];
            for (int i = 0; i < tints.length; i++) {
                tints[i] = i;
            }
        } else if (!list.isArray() || list.size == 0) {
            problems.add(where + ": tints must be a list of palette indices 0 to " + (InstanceRecord.TINTS - 1));
            tints = new int[] {0};
        } else {
            tints = new int[list.size];
            int i = 0;
            for (JsonValue v = list.child; v != null; v = v.next, i++) {
                int index = v.isNumber() ? v.asInt() : -1;
                if (index < 0 || index >= InstanceRecord.TINTS) {
                    problems.add(where + ": tint " + i + " must be 0 to " + (InstanceRecord.TINTS - 1) + " (was "
                            + v + ")");
                }
                tints[i] = index;
            }
        }
        float[] size = range(e, "size", 0.8f, 1.2f, 0.5f, 1.5f, where, problems);
        if (problems.size() > before) {
            return null;
        }
        return new Grass(kind, model, material, density, slope, meadow, tints, size[0], size[1]);
    }

    private static Tree tree(JsonValue e, String where, List<String> problems) {
        int before = problems.size();
        if (!known(e, TREE_FIELDS, where, problems)) {
            return null;
        }
        String kind = required(e, "kind", where, problems);
        String model = required(e, "model", where, problems);
        String material = e.getString("material", null);
        String trunk = e.getString("trunk", null);
        float spacing = e.getFloat("spacing", CoverPlanner.TREE_LATTICE);
        if (spacing < CoverPlanner.TREE_LATTICE) {
            problems.add(where + ": spacing must be at least " + fmt(CoverPlanner.TREE_LATTICE) + " m (was "
                    + fmt(spacing) + ")");
        }
        float jungle = unit(e, "jungle", where, problems);
        float nearWater = e.getFloat("nearWater", -1f);
        if (e.has("nearWater") && !(nearWater > 0f && nearWater <= CoverPlanner.MAX_NEAR_WATER)) {
            problems.add(where + ": nearWater must be over 0 and at most " + fmt(CoverPlanner.MAX_NEAR_WATER)
                    + " m (was " + fmt(nearWater) + ")");
        }
        float slope = slope(e, 30f, where, problems);
        float[] scale = range(e, "scale", 0.8f, 1.2f, 0.1f, 10f, where, problems);
        float canopy = e.getFloat("canopy", 2.5f);
        if (canopy < 0f || canopy > CoverPlanner.MAX_CANOPY) {
            problems.add(where + ": canopy must be 0 to " + fmt(CoverPlanner.MAX_CANOPY) + " m (was " + fmt(canopy)
                    + ")");
        }
        if (problems.size() > before) {
            return null;
        }
        return new Tree(kind, model, material, trunk, spacing, jungle, nearWater, slope, scale[0], scale[1], canopy);
    }

    private static boolean known(JsonValue e, Set<String> fields, String where, List<String> problems) {
        if (!e.isObject()) {
            problems.add(where + ": must be an object");
            return false;
        }
        for (JsonValue f = e.child; f != null; f = f.next) {
            if (!fields.contains(f.name)) {
                problems.add(where + ": unknown field \"" + f.name + "\"");
            }
        }
        return true;
    }

    private static String required(JsonValue e, String name, String where, List<String> problems) {
        String v = e.getString(name, null);
        if (v == null || v.isEmpty()) {
            problems.add(where + ": needs \"" + name + "\"");
        }
        return v;
    }

    private static float slope(JsonValue e, float fallback, String where, List<String> problems) {
        float slope = e.getFloat("slope", fallback);
        if (slope < 0f || slope > 90f) {
            problems.add(where + ": slope must be 0 to 90 (was " + fmt(slope) + ")");
        }
        return slope;
    }

    /** A 0-to-1 threshold, or -1 when the field is not there. */
    private static float unit(JsonValue e, String name, String where, List<String> problems) {
        if (!e.has(name)) {
            return -1f;
        }
        float v = e.getFloat(name);
        if (v < 0f || v > 1f) {
            problems.add(where + ": " + name + " must be 0 to 1 (was " + fmt(v) + ")");
        }
        return v;
    }

    private static float[] range(JsonValue e, String name, float min, float max, float low, float high, String where,
            List<String> problems) {
        JsonValue v = e.get(name);
        if (v == null) {
            return new float[] {min, max};
        }
        if (!v.isArray() || v.size != 2 || !v.child.isNumber() || !v.child.next.isNumber()) {
            problems.add(where + ": " + name + " must be [min, max]");
            return new float[] {min, max};
        }
        float a = v.child.asFloat();
        float b = v.child.next.asFloat();
        if (a > b || a < low || b > high) {
            problems.add(where + ": " + name + " must be [min, max] within " + fmt(low) + " to " + fmt(high)
                    + " (was [" + fmt(a) + ", " + fmt(b) + "])");
        }
        return new float[] {a, b};
    }

    private static String fmt(float v) {
        return String.format(Locale.ROOT, "%.2f", v).replaceAll("\\.?0+$", "");
    }
}
