package dev.ember3d.kit.inventory;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.save.SaveData;
import java.util.List;

/**
 * What an entity carries (F3-046): a count per item ID, in the order items were first added. Limits come from the
 * {@link ItemCatalog} passed to {@link #add}.
 */
@PublicApi
public final class Inventory {

    private static final Log LOG = Log.get("inventory");

    private final Array<String> items = new Array<>(true, 8);
    private final IntArray counts = new IntArray(true, 8);

    /**
     * Adds up to {@code count} of an item, clamped to its limit.
     *
     * @return how many fitted (0 when it is full)
     */
    public int add(ItemCatalog catalog, String item, int count) {
        if (count < 0) {
            throw new IllegalArgumentException("count must be 0 or more (was " + count + ")");
        }
        ItemDef def = catalog.get(item);
        int i = items.indexOf(item, false);
        int have = i < 0 ? 0 : counts.get(i);
        int fits = def.limit() == 0 ? count : Math.max(0, Math.min(count, def.limit() - have));
        if (fits == 0) {
            return 0;
        }
        if (i < 0) {
            items.add(item);
            counts.add(fits);
        } else {
            counts.set(i, have + fits);
        }
        return fits;
    }

    /** Removes up to {@code count}; returns how many were removed. */
    public int remove(String item, int count) {
        if (count < 0) {
            throw new IllegalArgumentException("count must be 0 or more (was " + count + ")");
        }
        int i = items.indexOf(item, false);
        if (i < 0) {
            return 0;
        }
        int removed = Math.min(count, counts.get(i));
        int left = counts.get(i) - removed;
        if (left == 0) {
            items.removeIndex(i);
            counts.removeIndex(i);
        } else {
            counts.set(i, left);
        }
        return removed;
    }

    public int count(String item) {
        int i = items.indexOf(item, false);
        return i < 0 ? 0 : counts.get(i);
    }

    public boolean has(String item, int count) {
        return count(item) >= count;
    }

    /** The number of different items carried. */
    public int size() {
        return items.size;
    }

    public String item(int index) {
        return items.get(index);
    }

    public int countAt(int index) {
        return counts.get(index);
    }

    public void clear() {
        items.clear();
        counts.clear();
    }

    /** Writes an {@code "items"} list of {@code {i: id, n: count}} into {@code into}. */
    public void save(SaveData into) {
        List<SaveData> list = into.list("items");
        list.clear();
        for (int i = 0; i < items.size; i++) {
            SaveData e = new SaveData();
            e.set("i", items.get(i));
            e.set("n", counts.get(i));
            list.add(e);
        }
    }

    /** Replaces the contents with what {@link #save} wrote; unknown items are skipped and logged. */
    public void load(SaveData from, ItemCatalog catalog) {
        clear();
        if (!from.has("items")) {
            return;
        }
        for (SaveData e : from.list("items")) {
            String id = e.getString("i", "");
            if (!catalog.contains(id)) {
                LOG.warn("Skipped a saved item that is no longer defined: " + id);
                continue;
            }
            add(catalog, id, Math.max(0, e.getInt("n", 0)));
        }
    }
}
