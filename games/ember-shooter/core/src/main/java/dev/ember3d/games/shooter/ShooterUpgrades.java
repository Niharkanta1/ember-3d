package dev.ember3d.games.shooter;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.kit.stats.Modifier;
import dev.ember3d.kit.stats.Stats;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The eight upgrades (F3-048, GD3-001), from {@code world/upgrades.json}: each is a set of stat modifiers with the
 * source {@code upgrade.<id>} (F3-045), so how many times it was taken is counted from the player's stats.
 */
final class ShooterUpgrades {

    static final String SOURCE_PREFIX = "upgrade.";

    record UpgradeDef(String id, String name, String text, int limit, List<Modifier> modifiers) {
        String source() {
            return SOURCE_PREFIX + id;
        }
    }

    private final Map<String, UpgradeDef> upgrades;

    private ShooterUpgrades(Map<String, UpgradeDef> upgrades) {
        this.upgrades = upgrades;
    }

    static ShooterUpgrades parse(JsonValue json, String source) {
        JsonValue list = json == null ? null : json.get("upgrades");
        if (list == null || !list.isArray()) {
            throw new IllegalArgumentException(source + ": expected {\"upgrades\": [...]}");
        }
        Map<String, UpgradeDef> map = new LinkedHashMap<>();
        for (JsonValue v = list.child; v != null; v = v.next) {
            String id = v.getString("id", "");
            String where = source + ": upgrade " + id;
            if (id.isBlank() || map.containsKey(id)) {
                throw new IllegalArgumentException(where + " has no id or is defined twice");
            }
            List<Modifier> modifiers = new ArrayList<>();
            JsonValue mods = v.get("modifiers");
            for (JsonValue m = mods == null ? null : mods.child; m != null; m = m.next) {
                String stat = m.getString("stat", "");
                if (m.has("add")) {
                    modifiers.add(Modifier.add(stat, m.getFloat("add"), SOURCE_PREFIX + id));
                } else if (m.has("multiply")) {
                    modifiers.add(Modifier.multiply(stat, m.getFloat("multiply"), SOURCE_PREFIX + id));
                } else {
                    throw new IllegalArgumentException(where + ": a modifier needs add or multiply");
                }
            }
            int limit = v.getInt("limit", 1);
            if (modifiers.isEmpty() || limit < 1) {
                throw new IllegalArgumentException(where + ": needs modifiers and a limit of 1 or more");
            }
            map.put(id, new UpgradeDef(id, v.getString("name", id), v.getString("text", ""), limit,
                    List.copyOf(modifiers)));
        }
        return new ShooterUpgrades(map);
    }

    UpgradeDef get(String id) {
        UpgradeDef d = upgrades.get(id);
        if (d == null) {
            throw new IllegalArgumentException("Unknown upgrade " + id);
        }
        return d;
    }

    List<UpgradeDef> all() {
        return Collections.unmodifiableList(new ArrayList<>(upgrades.values()));
    }

    /** How many times the upgrade was taken. */
    int stacks(Stats stats, String id) {
        UpgradeDef d = get(id);
        return stats.count(d.source()) / d.modifiers().size();
    }

    boolean atLimit(Stats stats, String id) {
        return stacks(stats, id) >= get(id).limit();
    }

    /** Up to {@code n} different upgrades not at their limit, drawn with {@code random}, in pool order. */
    List<UpgradeDef> offer(RandomXS128 random, Stats stats, int n) {
        List<UpgradeDef> open = new ArrayList<>();
        for (UpgradeDef d : upgrades.values()) {
            if (!atLimit(stats, d.id())) {
                open.add(d);
            }
        }
        List<UpgradeDef> out = new ArrayList<>();
        while (out.size() < n && !open.isEmpty()) {
            out.add(open.remove(random.nextInt(open.size())));
        }
        return out;
    }

    /** Takes one more stack of the upgrade; false at its limit. */
    boolean take(Stats stats, String id) {
        if (atLimit(stats, id)) {
            return false;
        }
        for (Modifier m : get(id).modifiers()) {
            stats.add(m);
        }
        return true;
    }
}
