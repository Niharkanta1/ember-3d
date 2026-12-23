package dev.ember3d.kit.equipment;

import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.save.SaveData;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What an entity wears (F3-135), by slot. {@link EquipmentSystem} changes it. An entity without it can wear nothing.
 */
@PublicApi
public final class Equipment {

    /** Items worn from the start, without having been in a bag; for prefabs. Read once. */
    public String[] wears = {};

    final Map<String, String> items = new LinkedHashMap<>();
    /** The models shown, by slot. */
    final Map<String, EntityRef> shown = new LinkedHashMap<>();
    /** Stats and models are not made yet for what is in {@link #items}. */
    boolean stale = true;
    boolean started;

    /** The item in a slot, or an empty text. A slot that an item takes besides its own is empty as well. */
    public String item(String slot) {
        return items.getOrDefault(slot, "");
    }

    /** Whether an item is worn in any slot. */
    public boolean wears(String item) {
        return items.containsValue(item);
    }

    /** Writes the items; stats and models are made anew from them. */
    public void save(SaveData into) {
        SaveData slots = new SaveData();
        for (Map.Entry<String, String> each : items.entrySet()) {
            slots.set(each.getKey(), each.getValue());
        }
        into.set("equipment", slots);
    }

    /**
     * Goes back to what {@link #save} wrote; stats and models follow in the next frame. Load {@code Stats} in the same
     * frame, if at all. Without anything saved, nothing is worn.
     */
    public void load(SaveData from) {
        items.clear();
        SaveData slots = from.has("equipment") ? from.child("equipment") : new SaveData();
        for (String slot : slots.keys()) {
            items.put(slot, slots.getString(slot, ""));
        }
        started = true;
        stale = true;
    }
}
