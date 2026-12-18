package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The scatter rules of a theme (F3-079), from a {@code scatter/<id>.scatter.json} file that the theme names in
 * {@code "props"}: a list of entries, applied in order, each placing props or items over an area.
 *
 * <pre>{@code
 * { "entries": [
 *   { "prefab": "prefab.barrel", "count": [4, 8], "groups": { "size": [2, 4], "spread": 1.2 }, "slope": 5,
 *     "spacing": 1.0, "near": { "cliff": 6 } },
 *   { "prefab": "prefab.crate", "count": [6, 10], "slope": 30, "spacing": 1.2, "near": { "cliff": 1.5 },
 *     "turn": "face-cliff" },
 *   { "loot": "loot.area-common", "count": [1, 2], "near": { "detour": 8 }, "layer": "item" } ] }
 * }</pre>
 *
 * Fields of an entry: {@code prefab} or {@code prefabs} (a list of {@code {"prefab", "weight"}}) or {@code loot};
 * {@code count} ([min, max] per area) or {@code per100} (per 100 m²); {@code spacing} (metres, 1 by default);
 * {@code slope} (degrees, 30 by default); {@code near} and {@code away} ({@code cliff}, {@code water}, {@code gate},
 * {@code path}, {@code group:<tag>}; {@code near} also {@code detour}) with distances in metres; {@code groups}
 * ({@code size} [min, max] and {@code spread} metres); {@code turn} ({@code random}, the default, {@code face-cliff} or
 * {@code none}); {@code layer} ({@code prop}, or {@code item}, the default of a loot entry); {@code tag}. Immutable.
 */
@PublicApi
public final class ScatterRules {

    /** The current file version; files without one are read as this. */
    public static final int VERSION = 1;
    /** How far from the path a detour starts, in metres. */
    public static final float DETOUR_MIN = 6f;

    private static final Set<String> FIELDS = Set.of("prefab", "prefabs", "loot", "count", "per100", "spacing",
            "slope", "near", "away", "groups", "turn", "layer", "tag");

    private final String source;
    private final List<ScatterEntry> entries;

    private ScatterRules(String source, List<ScatterEntry> entries) {
        this.source = source;
        this.entries = List.copyOf(entries);
    }

    /** Rules made in code, for tests and tools. */
    public static ScatterRules of(String source, List<ScatterEntry> entries) {
        return new ScatterRules(Objects.requireNonNull(source, "source"), entries);
    }

    /**
     * Reads rules; every problem is listed.
     *
     * @param source names the file in messages
     * @throws ProcgenException if the file has mistakes
     */
    public static ScatterRules parse(JsonValue json, String source) {
        Objects.requireNonNull(json, "json");
        Objects.requireNonNull(source, "source");
        List<String> problems = new ArrayList<>();
        int version = json.getInt("version", VERSION);
        if (version != VERSION) {
            problems.add(source + ": version " + version + " is not known (this engine reads " + VERSION + ")");
        }
        JsonValue list = json.get("entries");
        List<ScatterEntry> entries = new ArrayList<>();
        if (list == null || !list.isArray()) {
            problems.add(source + ": needs \"entries\", a list");
        } else {
            int i = 0;
            for (JsonValue e = list.child; e != null; e = e.next, i++) {
                ScatterEntry entry = entry(e, source + ": entry " + i, problems);
                if (entry != null) {
                    entries.add(entry);
                }
            }
        }
        if (!problems.isEmpty()) {
            throw new ProcgenException("Scatter rules are invalid", problems);
        }
        return new ScatterRules(source, entries);
    }

    /** The file the rules came from, for messages. */
    public String source() {
        return source;
    }

    public int entryCount() {
        return entries.size();
    }

    public ScatterEntry entry(int index) {
        return entries.get(index);
    }

    private static ScatterEntry entry(JsonValue e, String where, List<String> problems) {
        int before = problems.size();
        if (!e.isObject()) {
            problems.add(where + ": must be an object");
            return null;
        }
        for (JsonValue f = e.child; f != null; f = f.next) {
            if (!FIELDS.contains(f.name)) {
                problems.add(where + ": unknown field \"" + f.name + "\"");
            }
        }
        List<String> prefabs = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        String loot = e.getString("loot", null);
        int kinds = (e.has("prefab") ? 1 : 0) + (e.has("prefabs") ? 1 : 0) + (loot != null ? 1 : 0);
        if (kinds != 1) {
            problems.add(where + ": needs exactly one of \"prefab\", \"prefabs\" and \"loot\"");
        }
        if (e.has("prefab")) {
            prefabs.add(e.getString("prefab"));
            weights.add(1);
        }
        JsonValue many = e.get("prefabs");
        if (many != null) {
            for (JsonValue p = many.child; p != null; p = p.next) {
                String id = p.getString("prefab", null);
                int weight = p.getInt("weight", 1);
                if (id == null || weight < 1) {
                    problems.add(where + ": each of \"prefabs\" needs \"prefab\" and a weight of 1 or more");
                } else {
                    prefabs.add(id);
                    weights.add(weight);
                }
            }
            if (prefabs.isEmpty()) {
                problems.add(where + ": \"prefabs\" is empty");
            }
        }
        boolean perArea = !e.has("per100");
        if (e.has("count") == e.has("per100")) {
            problems.add(where + ": needs exactly one of \"count\" and \"per100\"");
        }
        int[] count = range(e.get(perArea ? "count" : "per100"), perArea ? "count" : "per100", 0, where, problems);
        float spacing = e.getFloat("spacing", 1f);
        if (spacing < 0f) {
            problems.add(where + ": spacing must be 0 or more (was " + fmt(spacing) + ")");
        }
        float slope = e.getFloat("slope", 30f);
        if (slope < 0f || slope > 90f) {
            problems.add(where + ": slope must be 0 to 90 (was " + fmt(slope) + ")");
        }
        Map<ScatterEntry.Near, Float> near = new EnumMap<>(ScatterEntry.Near.class);
        Map<String, Float> nearGroup = new HashMap<>();
        Map<ScatterEntry.Near, Float> away = new EnumMap<>(ScatterEntry.Near.class);
        distances(e.get("near"), "near", near, nearGroup, true, where, problems);
        distances(e.get("away"), "away", away, null, false, where, problems);
        Float detour = near.get(ScatterEntry.Near.DETOUR);
        if (detour != null && detour <= DETOUR_MIN) {
            problems.add(where + ": near.detour must be over " + fmt(DETOUR_MIN) + " m (was " + fmt(detour) + ")");
        }
        int groupMin = 1;
        int groupMax = 1;
        float spread = 0f;
        JsonValue groups = e.get("groups");
        if (groups != null) {
            int[] size = range(groups.get("size"), "groups.size", 1, where, problems);
            groupMin = size[0];
            groupMax = size[1];
            spread = groups.getFloat("spread", 1f);
            if (spread <= 0f) {
                problems.add(where + ": groups.spread must be over 0 (was " + fmt(spread) + ")");
            }
        }
        ScatterEntry.Turn turn = switch (e.getString("turn", "random")) {
            case "random" -> ScatterEntry.Turn.RANDOM;
            case "face-cliff" -> ScatterEntry.Turn.FACE_CLIFF;
            case "none" -> ScatterEntry.Turn.NONE;
            default -> {
                problems.add(where + ": turn must be \"random\", \"face-cliff\" or \"none\" (was \""
                        + e.getString("turn") + "\")");
                yield ScatterEntry.Turn.RANDOM;
            }
        };
        ScatterEntry.Layer layer = switch (e.getString("layer", loot != null ? "item" : "prop")) {
            case "prop" -> ScatterEntry.Layer.PROP;
            case "item" -> ScatterEntry.Layer.ITEM;
            default -> {
                problems.add(where + ": layer must be \"prop\" or \"item\" (was \"" + e.getString("layer") + "\")");
                yield ScatterEntry.Layer.PROP;
            }
        };
        if (problems.size() > before) {
            return null;
        }
        return new ScatterEntry(prefabs, weights, loot, count[0], count[1], perArea, spacing, slope, near, nearGroup,
                away, groupMin, groupMax, spread, turn, layer, e.getString("tag", null));
    }

    private static int[] range(JsonValue v, String name, int least, String where, List<String> problems) {
        if (v == null) {
            return new int[] {least, least};
        }
        if (!v.isArray() || v.size != 2 || !v.child.isNumber() || !v.child.next.isNumber()) {
            problems.add(where + ": " + name + " must be [min, max]");
            return new int[] {least, least};
        }
        int min = v.child.asInt();
        int max = v.child.next.asInt();
        if (min < least || max < min) {
            problems.add(where + ": " + name + " must be [min, max] with " + least + " <= min <= max (was [" + min
                    + ", " + max + "])");
        }
        return new int[] {min, max};
    }

    private static void distances(JsonValue v, String name, Map<ScatterEntry.Near, Float> out,
            Map<String, Float> groups, boolean near, String where, List<String> problems) {
        if (v == null) {
            return;
        }
        if (!v.isObject()) {
            problems.add(where + ": " + name + " must be an object of distances");
            return;
        }
        for (JsonValue d = v.child; d != null; d = d.next) {
            if (!d.isNumber() || d.asFloat() < 0f) {
                problems.add(where + ": " + name + "." + d.name + " must be a distance of 0 or more");
                continue;
            }
            if (d.name.startsWith("group:") && d.name.length() > 6) {
                if (groups == null) {
                    problems.add(where + ": " + name + " cannot name a group");
                } else {
                    groups.put(d.name.substring(6), d.asFloat());
                }
                continue;
            }
            ScatterEntry.Near kind = switch (d.name) {
                case "cliff" -> ScatterEntry.Near.CLIFF;
                case "water" -> ScatterEntry.Near.WATER;
                case "gate" -> ScatterEntry.Near.GATE;
                case "path" -> ScatterEntry.Near.PATH;
                case "detour" -> near ? ScatterEntry.Near.DETOUR : null;
                default -> null;
            };
            if (kind == null) {
                problems.add(where + ": " + name + " knows cliff, water, gate, path" + (near ? ", detour" : "")
                        + " and group:<tag> (was \"" + d.name + "\")");
            } else {
                out.put(kind, d.asFloat());
            }
        }
    }

    private static String fmt(float v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }
}
