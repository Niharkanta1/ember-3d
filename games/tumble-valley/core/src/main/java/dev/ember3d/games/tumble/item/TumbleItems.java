package dev.ember3d.games.tumble.item;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.kit.inventory.ItemCatalog;
import dev.ember3d.kit.inventory.ItemStack;
import dev.ember3d.kit.inventory.LootTables;
import dev.ember3d.kit.procgen.LootRoller;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The items and loot tables (F3-093), from {@code world.items} ({@code items/items.json}) and {@code world.loot}
 * ({@code loot/loot.json}): the catalog of the inventory kit (F3-046), what each item does ({@link ItemKind}), and the
 * roller that places items on the areas' detours (F3-079) and drops them from broken props (F3-087). A roll is seeded
 * by the caller, so an area's items are the same every time it is made.
 */
public final class TumbleItems {

    public static final String SCRAP = "scrap";
    public static final String GATE_KEY = "gate-key";
    public static final String CHIP = "upgrade-chip";
    /** The eight kinds of GD3-002; the weapons are items too, tagged {@code weapon}. */
    public static final List<String> KINDS = List.of(SCRAP, "repair-small", "repair-big", "shield-cell", "ammo-box",
            "grenade-pack", GATE_KEY, CHIP);
    public static final String HEAL = "heal";
    public static final String SHIELD = "shield";
    public static final String AMMO = "ammo";
    public static final String GRENADES = "grenades";
    public static final String WEAPON = "weapon";

    private final ItemCatalog catalog;
    private final LootTables tables;
    private final Map<String, ItemKind> kinds;
    private final RandomXS128 random = new RandomXS128(1L);
    private final List<ItemStack> rolled = new ArrayList<>(4);

    private TumbleItems(ItemCatalog catalog, LootTables tables, Map<String, ItemKind> kinds) {
        this.catalog = catalog;
        this.tables = tables;
        this.kinds = kinds;
    }

    public static TumbleItems read(Assets assets) {
        return read(id -> assets.get(id, JsonValue.class));
    }

    /**
     * Reads {@code world.items} and {@code world.loot}.
     *
     * @throws IllegalArgumentException naming the file: a wrong item, a table naming an unknown item, or one of the
     *     eight kinds missing
     */
    public static TumbleItems read(Function<String, JsonValue> json) {
        JsonValue items = json.apply("world.items");
        ItemCatalog catalog = ItemCatalog.parse(items, "world.items");
        LootTables tables = LootTables.parse(json.apply("world.loot"), "world.loot", catalog);
        Map<String, ItemKind> kinds = new LinkedHashMap<>();
        for (JsonValue v = items.get("items").child; v != null; v = v.next) {
            ItemKind k = ItemKind.parse(v);
            kinds.put(k.id(), k);
        }
        for (String k : KINDS) {
            if (!kinds.containsKey(k)) {
                throw new IllegalArgumentException("world.items: the item " + k + " is missing");
            }
        }
        return new TumbleItems(catalog, tables, Collections.unmodifiableMap(kinds));
    }

    public ItemCatalog catalog() {
        return catalog;
    }

    public LootTables tables() {
        return tables;
    }

    /** @throws IllegalArgumentException for an unknown item */
    public ItemKind kind(String item) {
        ItemKind k = kinds.get(item);
        if (k == null) {
            throw new IllegalArgumentException("Unknown item " + item + " (known: " + kinds.keySet() + ")");
        }
        return k;
    }

    /**
     * Places one item for a table: the prefab of the first item the table rolls with the seed, or nothing. For the
     * scatter of the areas and for the drops of broken props, which both place one pickup.
     */
    public LootRoller roller() {
        return (table, seed) -> {
            if (table == null || !tables.contains(table)) {
                return null;
            }
            random.setSeed(seed == 0L ? 1L : seed);
            rolled.clear();
            tables.roll(table, random, rolled);
            return rolled.isEmpty() ? null : catalog.get(rolled.get(0).item()).prefab();
        };
    }
}
