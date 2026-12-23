package dev.ember3d.kit.equipment;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import dev.ember3d.kit.stats.Modifier;
import dev.ember3d.kit.stats.ModifierKind;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which items can be worn and what they do (F3-135), from a {@code json} asset:
 * <pre>{@code
 * { "version": 1, "slots": ["hand", "off-hand", "head"], "items": [
 *   { "item": "sword", "slot": "hand", "stats": [ { "attribute": "damage", "add": 6 } ],
 *     "prefab": "prefab.held-sword", "bone": "handslot.r" },
 *   { "item": "axe", "slot": "hand", "also": ["off-hand"], "stats": [ { "attribute": "damage", "add": 11 },
 *     { "attribute": "speed", "multiply": -0.1 } ], "prefab": "prefab.held-axe", "bone": "handslot.r",
 *     "offset": [0, 0.1, 0], "turn": [0, 90, 0] } ] }
 * }</pre>
 * {@code also} names slots that the item needs empty besides its own. {@code prefab} is what is shown; without it only
 * the stats change.
 */
@PublicApi
public final class EquipmentCatalog {

    record Gear(String item, String slot, List<String> also, List<Modifier> stats, String prefab, String bone,
            Vector3 offset, Vector3 turn) {

        boolean takes(String other) {
            return slot.equals(other) || also.contains(other);
        }

        boolean clashes(Gear other) {
            if (takes(other.slot)) {
                return true;
            }
            for (String each : other.also) {
                if (takes(each)) {
                    return true;
                }
            }
            return false;
        }
    }

    private final String source;
    private final Set<String> slots;
    private final Map<String, Gear> items;

    private EquipmentCatalog(String source, Set<String> slots, Map<String, Gear> items) {
        this.source = source;
        this.slots = Collections.unmodifiableSet(slots);
        this.items = items;
    }

    /**
     * Reads an equipment file.
     *
     * @param source its name for messages
     * @throws IllegalArgumentException naming everything that is wrong in it, a line each
     */
    public static EquipmentCatalog parse(JsonValue json, String source) {
        List<String> wrong = new ArrayList<>();
        Set<String> slots = new LinkedHashSet<>();
        Map<String, Gear> items = new LinkedHashMap<>();
        if (json == null || !json.isObject() || json.get("slots") == null || !json.get("slots").isArray()
                || json.get("items") == null || !json.get("items").isArray()) {
            throw new IllegalArgumentException(source
                    + ": expected { \"version\": 1, \"slots\": [ ... ], \"items\": [ ... ] }");
        }
        if (json.getInt("version", 0) != 1) {
            wrong.add(source + ": version " + json.getInt("version", 0) + " is not known; this engine reads 1");
        }
        for (JsonValue v = json.get("slots").child; v != null; v = v.next) {
            if (!v.isString() || v.asString().isBlank() || !slots.add(v.asString())) {
                wrong.add(source + ": slots must be names, each once (was " + v.toString() + ")");
            }
        }
        int number = 0;
        for (JsonValue v = json.get("items").child; v != null; v = v.next) {
            number++;
            String item = v.isObject() ? v.getString("item", "") : "";
            String where = source + ": item " + (item.isBlank() ? "#" + number : "\"" + item + "\"");
            if (item.isBlank()) {
                wrong.add(where + " has no \"item\"");
                continue;
            }
            Gear gear = gear(v, item, slots, where, wrong);
            if (items.put(item, gear) != null) {
                wrong.add(where + " is there twice");
            }
        }
        if (!wrong.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", wrong));
        }
        return new EquipmentCatalog(source, slots, items);
    }

    private static Gear gear(JsonValue v, String item, Set<String> slots, String where, List<String> wrong) {
        String slot = v.getString("slot", "");
        if (!slots.contains(slot)) {
            wrong.add(where + ": unknown slot \"" + slot + "\" (known: " + slots + ")");
        }
        List<String> also = new ArrayList<>();
        JsonValue named = v.get("also");
        for (JsonValue each = named == null ? null : named.child; each != null; each = each.next) {
            also.add(each.asString());
            if (!slots.contains(each.asString()) || each.asString().equals(slot)) {
                wrong.add(where + ": also must name other slots (was \"" + each.asString() + "\", known: " + slots
                        + ")");
            }
        }
        List<Modifier> stats = new ArrayList<>();
        JsonValue changes = v.get("stats");
        for (JsonValue each = changes == null ? null : changes.child; each != null; each = each.next) {
            ModifierKind kind = null;
            int kinds = 0;
            for (ModifierKind k : ModifierKind.values()) {
                if (each.has(k.name().toLowerCase(java.util.Locale.ROOT))) {
                    kind = k;
                    kinds++;
                }
            }
            JsonValue value = kinds == 1 ? each.get(kind.name().toLowerCase(java.util.Locale.ROOT)) : null;
            if (value == null || !value.isNumber() || each.getString("attribute", "").isBlank()) {
                wrong.add(where + ": each of stats needs an attribute and one number: add, multiply or override");
            } else {
                stats.add(new Modifier(each.getString("attribute"), kind, value.asFloat(), "equip:" + slot, 0f));
            }
        }
        String prefab = v.getString("prefab", "");
        String bone = v.getString("bone", "");
        if (prefab.isEmpty() != bone.isEmpty()) {
            wrong.add(where + ": prefab and bone belong together");
        }
        return new Gear(item, slot, List.copyOf(also), List.copyOf(stats), prefab, bone,
                vector(v.get("offset"), where + ": offset", wrong), vector(v.get("turn"), where + ": turn", wrong));
    }

    private static Vector3 vector(JsonValue v, String where, List<String> wrong) {
        if (v == null) {
            return new Vector3();
        }
        if (!v.isArray() || v.size != 3 || !v.get(0).isNumber() || !v.get(1).isNumber() || !v.get(2).isNumber()) {
            wrong.add(where + " must be three numbers");
            return new Vector3();
        }
        return new Vector3(v.getFloat(0), v.getFloat(1), v.getFloat(2));
    }

    /** The slots, in the order of the file. */
    public Collection<String> slots() {
        return slots;
    }

    /** The items that can be worn. */
    public Collection<String> items() {
        return Collections.unmodifiableSet(items.keySet());
    }

    public boolean contains(String item) {
        return items.containsKey(item);
    }

    /** @throws IllegalArgumentException for an item that cannot be worn */
    public String slot(String item) {
        return get(item).slot;
    }

    Gear get(String item) {
        Gear gear = items.get(item);
        if (gear == null) {
            throw new IllegalArgumentException("The item \"" + item + "\" is not in " + source + " (known: "
                    + items.keySet() + ")");
        }
        return gear;
    }

    void needSlot(String slot) {
        if (!slots.contains(slot)) {
            throw new IllegalArgumentException("Unknown slot \"" + slot + "\" (known: " + slots + ")");
        }
    }

    String source() {
        return source;
    }
}
