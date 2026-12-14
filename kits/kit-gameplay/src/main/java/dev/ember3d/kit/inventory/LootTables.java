package dev.ember3d.kit.inventory;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Weighted loot tables (F3-046), parsed from a JSON asset:
 * {@code {"tables": {"crate": {"rolls": 1, "entries": [{"weight": 3, "item": "scrap", "min": 1, "max": 2},
 * {"table": "rare"}, {"weight": 2}]}}}}. An entry drops an item (a count from {@code min} to {@code max}), rolls
 * another table, or drops nothing. Rolls use the caller's random, so a seed gives the same loot every time.
 */
@PublicApi
public final class LootTables {

    /** Deepest nesting of tables; deeper chains are refused at parse time. */
    public static final int MAX_DEPTH = 8;

    private record Entry(int weight, String item, String table, int min, int max) {
    }

    private record Table(int rolls, Entry[] entries, int totalWeight) {
    }

    private final Map<String, Table> tables;

    private LootTables(Map<String, Table> tables) {
        this.tables = tables;
    }

    /**
     * Parses the tables and checks them against the catalog.
     *
     * @throws IllegalArgumentException naming the source and the table: unknown items or tables, bad numbers, cycles
     */
    public static LootTables parse(JsonValue json, String source, ItemCatalog catalog) {
        JsonValue all = json == null ? null : json.get("tables");
        if (all == null || !all.isObject()) {
            throw new IllegalArgumentException(source + ": expected {\"tables\": {...}}");
        }
        Map<String, Table> map = new LinkedHashMap<>();
        for (JsonValue t = all.child; t != null; t = t.next) {
            String where = source + ": table " + t.name;
            int rolls = t.getInt("rolls", 1);
            if (rolls < 0) {
                throw new IllegalArgumentException(where + ": rolls must be 0 or more");
            }
            JsonValue list = t.get("entries");
            if (list == null || !list.isArray() || list.size == 0) {
                throw new IllegalArgumentException(where + " has no entries");
            }
            List<Entry> entries = new ArrayList<>();
            int total = 0;
            for (JsonValue e = list.child; e != null; e = e.next) {
                int weight = e.getInt("weight", 1);
                String item = e.getString("item", null);
                String table = e.getString("table", null);
                int min = e.getInt("min", 1);
                int max = e.getInt("max", min);
                if (weight <= 0 || min < 0 || max < min) {
                    throw new IllegalArgumentException(where + ": an entry needs weight > 0 and 0 <= min <= max");
                }
                if (item != null && table != null) {
                    throw new IllegalArgumentException(where + ": an entry has an item or a table, not both");
                }
                if (item != null && !catalog.contains(item)) {
                    throw new IllegalArgumentException(where + ": unknown item " + item);
                }
                entries.add(new Entry(weight, item, table, min, max));
                total += weight;
            }
            map.put(t.name, new Table(rolls, entries.toArray(new Entry[0]), total));
        }
        for (Map.Entry<String, Table> t : map.entrySet()) {
            for (Entry e : t.getValue().entries()) {
                if (e.table() != null && !map.containsKey(e.table())) {
                    throw new IllegalArgumentException(source + ": table " + t.getKey() + ": unknown table "
                            + e.table());
                }
            }
        }
        LootTables tables = new LootTables(map);
        for (String name : map.keySet()) {
            tables.checkDepth(source, name, new HashSet<>(), 0);
        }
        return tables;
    }

    private void checkDepth(String source, String name, Set<String> path, int depth) {
        if (!path.add(name)) {
            throw new IllegalArgumentException(source + ": table " + name + " rolls itself (" + path + ")");
        }
        if (depth >= MAX_DEPTH) {
            throw new IllegalArgumentException(source + ": tables nest deeper than " + MAX_DEPTH + " at " + name);
        }
        for (Entry e : tables.get(name).entries()) {
            if (e.table() != null) {
                checkDepth(source, e.table(), path, depth + 1);
            }
        }
        path.remove(name);
    }

    public boolean contains(String table) {
        return tables.containsKey(table);
    }

    /**
     * Rolls a table and adds what dropped to {@code out} (nothing for empty entries).
     *
     * @throws IllegalArgumentException for an unknown table
     */
    public void roll(String table, RandomXS128 random, List<ItemStack> out) {
        Table t = tables.get(table);
        if (t == null) {
            throw new IllegalArgumentException("Unknown loot table " + table + " (known: " + tables.keySet() + ")");
        }
        for (int r = 0; r < t.rolls(); r++) {
            int pick = random.nextInt(t.totalWeight());
            for (Entry e : t.entries()) {
                pick -= e.weight();
                if (pick >= 0) {
                    continue;
                }
                if (e.item() != null) {
                    int count = e.min() + (e.max() > e.min() ? random.nextInt(e.max() - e.min() + 1) : 0);
                    if (count > 0) {
                        out.add(new ItemStack(e.item(), count));
                    }
                } else if (e.table() != null) {
                    roll(e.table(), random, out);
                }
                break;
            }
        }
    }
}
