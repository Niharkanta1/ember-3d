package dev.ember3d.games.tumble.enemy;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * The enemies' data (F3-092): the kinds from {@code enemies/<id>.json} and the fights' rules from
 * {@code world/fights.json}: how many may be alive, each theme's budget by an area's depth and its mix of kinds, and
 * where they may come from.
 *
 * <pre>{@code
 * { "maxAlive": 24,
 *   "budget": { "forest": [2, 1], "quarry": [5, 1] },            // base + per depth from the safe place
 *   "mix": { "forest": { "scuttler": 1 }, "quarry": { "scuttler": 3, "lobber": 2, "bruiser": 1 } },
 *   "spawn": { "fromPlayer": 10, "offPath": 3, "barrierHeight": 3 } }
 * }</pre>
 */
public final class EnemyData {

    /** The kinds, in the order their files are read. */
    public static final List<String> KINDS = List.of("scuttler", "lobber", "bruiser");
    static final String FIGHTS = "world.fights";
    static final String KIND_PREFIX = "enemy.";
    private static final Set<String> KEYS = Set.of("maxAlive", "budget", "mix", "spawn");
    private static final Set<String> SPAWN_KEYS = Set.of("fromPlayer", "offPath", "barrierHeight");

    private final Map<String, EnemyKind> kinds;
    private final int maxAlive;
    private final Map<String, float[]> budgets;
    private final Map<String, String[]> mixKinds;
    private final Map<String, float[]> mixWeights;
    /** Spawns are at least this far from the player, metres. */
    public final float fromPlayer;
    /** And this far from the line between the gates and the area's middle, metres. */
    public final float offPath;
    /** The height of the barriers that close the gates, metres. */
    public final float barrierHeight;

    private EnemyData(Map<String, EnemyKind> kinds, int maxAlive, Map<String, float[]> budgets,
            Map<String, String[]> mixKinds, Map<String, float[]> mixWeights, float fromPlayer, float offPath,
            float barrierHeight) {
        this.kinds = kinds;
        this.maxAlive = maxAlive;
        this.budgets = budgets;
        this.mixKinds = mixKinds;
        this.mixWeights = mixWeights;
        this.fromPlayer = fromPlayer;
        this.offPath = offPath;
        this.barrierHeight = barrierHeight;
    }

    /** Reads the data from loaded assets. */
    public static EnemyData read(Assets assets) {
        return read(id -> assets.get(id, JsonValue.class));
    }

    /**
     * Reads the data through {@code json} (an asset ID to its JSON).
     *
     * @throws IllegalArgumentException with every problem of a file, naming the file and the field
     */
    public static EnemyData read(Function<String, JsonValue> json) {
        Map<String, EnemyKind> kinds = new HashMap<>();
        for (String id : KINDS) {
            kinds.put(id, EnemyKind.read(id, json.apply(KIND_PREFIX + id), "enemies/" + id + ".json"));
        }
        JsonFields f = new JsonFields("world/fights.json", json.apply(FIGHTS)).known(KEYS);
        int maxAlive = f.integer("maxAlive", 1, 64);
        Map<String, float[]> budgets = new HashMap<>();
        JsonValue b = f.raw("budget");
        if (b == null || !b.isObject()) {
            f.problem("\"budget\" must map themes to [base, per depth]");
        } else {
            for (JsonValue t = b.child; t != null; t = t.next) {
                if (!t.isArray() || t.size != 2 || !t.child.isNumber() || !t.child.next.isNumber()
                        || t.child.asFloat() < 0f || t.child.next.asFloat() < 0f) {
                    f.problem("budget \"" + t.name + "\" must be [base, per depth], both 0 or more");
                } else {
                    budgets.put(t.name, new float[] {t.child.asFloat(), t.child.next.asFloat()});
                }
            }
        }
        Map<String, String[]> mixKinds = new HashMap<>();
        Map<String, float[]> mixWeights = new HashMap<>();
        JsonValue m = f.raw("mix");
        if (m == null || !m.isObject()) {
            f.problem("\"mix\" must map themes to weights of kinds");
        } else {
            for (JsonValue t = m.child; t != null; t = t.next) {
                String[] ids = new String[t.size];
                float[] weights = new float[t.size];
                int i = 0;
                for (JsonValue k = t.child; k != null; k = k.next, i++) {
                    ids[i] = k.name;
                    weights[i] = k.isNumber() ? k.asFloat() : -1f;
                    if (!kinds.containsKey(k.name)) {
                        f.problem("mix \"" + t.name + "\": \"" + k.name + "\" is not a kind (kinds: " + KINDS + ")");
                    } else if (!(weights[i] > 0f)) {
                        f.problem("mix \"" + t.name + "\": the weight of \"" + k.name + "\" must be above 0");
                    }
                }
                if (i == 0) {
                    f.problem("mix \"" + t.name + "\" names no kind");
                }
                mixKinds.put(t.name, ids);
                mixWeights.put(t.name, weights);
            }
        }
        JsonFields s = f.object("spawn").known(SPAWN_KEYS);
        float fromPlayer = s.number("fromPlayer", 0f, 30f);
        float offPath = s.number("offPath", 0f, 10f);
        float barrierHeight = s.number("barrierHeight", 1f, 10f);
        f.check();
        return new EnemyData(kinds, maxAlive, budgets, mixKinds, mixWeights, fromPlayer, offPath, barrierHeight);
    }

    /** The kind called {@code id}, or null. */
    public EnemyKind kind(String id) {
        return kinds.get(id);
    }

    /** The most enemies alive at once, the boss's helpers included (GD3-002: 24). */
    public int maxAlive() {
        return maxAlive;
    }

    /** The budget of an area of {@code theme} at {@code depth} from the safe place; 0 for a theme without one. */
    public int budget(String theme, int depth) {
        float[] b = budgets.get(theme);
        return b == null ? 0 : Math.round(b[0] + b[1] * depth);
    }

    /** A kind of {@code theme}'s mix by its weights, {@code roll} from 0 to 1; null for a theme without a mix. */
    public String pick(String theme, float roll) {
        String[] ids = mixKinds.get(theme);
        if (ids == null) {
            return null;
        }
        float[] w = mixWeights.get(theme);
        float total = 0f;
        for (float x : w) {
            total += x;
        }
        float at = roll * total;
        for (int i = 0; i < ids.length; i++) {
            at -= w[i];
            if (at < 0f) {
                return ids[i];
            }
        }
        return ids[ids.length - 1];
    }
}
