package dev.ember3d.kit.inventory;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The items a game knows (F3-046), parsed from a JSON asset: {@code {"items": [{"id": ..., ...}]}}. */
@PublicApi
public final class ItemCatalog {

    private final Map<String, ItemDef> items;

    private ItemCatalog(Map<String, ItemDef> items) {
        this.items = items;
    }

    /** A catalog of the given items (tests, code-defined items). */
    public static ItemCatalog of(ItemDef... defs) {
        Map<String, ItemDef> map = new LinkedHashMap<>();
        for (ItemDef d : defs) {
            if (map.put(d.id(), d) != null) {
                throw new IllegalArgumentException("Item " + d.id() + " is defined twice");
            }
        }
        return new ItemCatalog(map);
    }

    /**
     * Parses {@code {"items": [{"id", "name", "limit", "prefab", "perPickup", "tags"}]}}; {@code name} defaults to the
     * ID, {@code limit} to 0 (unlimited), {@code perPickup} to 0 (all in one pickup).
     *
     * @throws IllegalArgumentException naming the source and the item when an entry is wrong
     */
    public static ItemCatalog parse(JsonValue json, String source) {
        JsonValue list = json == null ? null : json.get("items");
        if (list == null || !list.isArray()) {
            throw new IllegalArgumentException(source + ": expected {\"items\": [...]}");
        }
        Map<String, ItemDef> map = new LinkedHashMap<>();
        int index = 0;
        for (JsonValue v = list.child; v != null; v = v.next, index++) {
            String id = v.getString("id", "");
            String where = source + ": item " + (id.isEmpty() ? "#" + index : id);
            if (id.isBlank()) {
                throw new IllegalArgumentException(where + " has no id");
            }
            int limit = v.getInt("limit", 0);
            int perPickup = v.getInt("perPickup", 0);
            if (limit < 0 || perPickup < 0) {
                throw new IllegalArgumentException(where + ": limit and perPickup must be 0 or more");
            }
            List<String> tags = new ArrayList<>();
            JsonValue t = v.get("tags");
            if (t != null) {
                for (JsonValue tag = t.child; tag != null; tag = tag.next) {
                    tags.add(tag.asString());
                }
            }
            ItemDef def = new ItemDef(id, v.getString("name", id), limit, v.getString("prefab", ""), perPickup, tags);
            if (map.put(id, def) != null) {
                throw new IllegalArgumentException(where + " is defined twice");
            }
        }
        return new ItemCatalog(map);
    }

    /** @throws IllegalArgumentException for an unknown ID */
    public ItemDef get(String id) {
        ItemDef d = items.get(id);
        if (d == null) {
            throw new IllegalArgumentException("Unknown item " + id + " (known: " + items.keySet() + ")");
        }
        return d;
    }

    public boolean contains(String id) {
        return items.containsKey(id);
    }

    public List<ItemDef> all() {
        return Collections.unmodifiableList(new ArrayList<>(items.values()));
    }
}
