package dev.ember3d.games.tumble.player;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.kit.inventory.Inventory;
import dev.ember3d.kit.stats.Modifier;
import dev.ember3d.kit.stats.Stats;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The upgrades of the station at the safe place (F3-093, as Ember Shooter's), from {@code upgrades.json}: each a set
 * of stat modifiers (F3-045) with the source {@code upgrade.<id>}, so how often one was taken is counted from the
 * salvager's stats and saved with them. One costs scrap, more for each time taken, and upgrade chips.
 */
public final class Upgrades {

    public static final String SOURCE_PREFIX = "upgrade.";
    public static final String SCRAP = "scrap";
    public static final String CHIP = "upgrade-chip";

    /** One upgrade: the scrap of its first stack (each next costs that much more) and the chips of each. */
    public record Upgrade(String id, String name, String text, int limit, int scrap, int chips,
            List<Modifier> modifiers) {

        public String source() {
            return SOURCE_PREFIX + id;
        }
    }

    private final Map<String, Upgrade> upgrades;

    private Upgrades(Map<String, Upgrade> upgrades) {
        this.upgrades = upgrades;
    }

    /**
     * Reads {@code {"upgrades": [{"id", "name", "text", "limit", "scrap", "chips", "modifiers": [{"stat", "add" or
     * "multiply"}]}]}}.
     *
     * @throws IllegalArgumentException naming the source and the upgrade when one is wrong
     */
    public static Upgrades parse(JsonValue json, String source) {
        JsonValue list = json == null ? null : json.get("upgrades");
        if (list == null || !list.isArray()) {
            throw new IllegalArgumentException(source + ": expected {\"upgrades\": [...]}");
        }
        Map<String, Upgrade> map = new LinkedHashMap<>();
        for (JsonValue v = list.child; v != null; v = v.next) {
            String id = v.getString("id", "");
            String where = source + ": upgrade " + id;
            if (id.isBlank() || map.containsKey(id)) {
                throw new IllegalArgumentException(where + " has no id or is defined twice");
            }
            List<Modifier> modifiers = new ArrayList<>();
            for (JsonValue m = v.get("modifiers") == null ? null : v.get("modifiers").child; m != null; m = m.next) {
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
            int scrap = v.getInt("scrap", 0);
            int chips = v.getInt("chips", 0);
            if (modifiers.isEmpty() || limit < 1 || scrap < 0 || chips < 0) {
                throw new IllegalArgumentException(where + ": needs modifiers, a limit of 1 or more and prices of 0 "
                        + "or more");
            }
            map.put(id, new Upgrade(id, v.getString("name", id), v.getString("text", ""), limit, scrap, chips,
                    List.copyOf(modifiers)));
        }
        return new Upgrades(map);
    }

    public List<Upgrade> all() {
        return Collections.unmodifiableList(new ArrayList<>(upgrades.values()));
    }

    /** @throws IllegalArgumentException for an unknown ID */
    public Upgrade get(String id) {
        Upgrade u = upgrades.get(id);
        if (u == null) {
            throw new IllegalArgumentException("Unknown upgrade " + id + " (known: " + upgrades.keySet() + ")");
        }
        return u;
    }

    /** How many times the upgrade was taken. */
    public int stacks(Stats stats, String id) {
        Upgrade u = get(id);
        return stats.count(u.source()) / u.modifiers().size();
    }

    /** The scrap the next stack costs. */
    public int scrapPrice(Stats stats, String id) {
        return get(id).scrap() * (stacks(stats, id) + 1);
    }

    public boolean atLimit(Stats stats, String id) {
        return stacks(stats, id) >= get(id).limit();
    }

    public boolean affordable(Stats stats, Inventory inventory, String id) {
        return !atLimit(stats, id) && inventory.has(SCRAP, scrapPrice(stats, id))
                && inventory.has(CHIP, get(id).chips());
    }

    /** Takes one more stack and pays for it; false when it is at its limit or too dear. */
    public boolean buy(Stats stats, Inventory inventory, String id) {
        if (!affordable(stats, inventory, id)) {
            return false;
        }
        inventory.remove(SCRAP, scrapPrice(stats, id));
        inventory.remove(CHIP, get(id).chips());
        for (Modifier m : get(id).modifiers()) {
            stats.add(m);
        }
        return true;
    }
}
