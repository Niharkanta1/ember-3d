# F3-046 — Inventory and loot

- Status: Implemented (2026-12-15); expanded 2026-12-15 when I3-530 started; approved under the developer's approval for the session,
  2026-12-15: "dont stop for my approval proceed with default approval for this session")
- Phase: 4
- Module / package: `kit-gameplay` (`kit.inventory`, new; ARCHITECTURE.md lists it for Phase 4, depending on
  `kit.common`)
- Depends on: F3-008 (`kit.common`: `Died`, `Despawn`), F3-040 (the game keeps opened containers in the world flags),
  GD3-001 (scrap, hearts, lockers)
- Task: I3-530

## Goal
Give games items, pickups and loot tables:
- what an entity carries;
- what drops when something dies or a container opens;
- how the player picks it up.

Drops are seeded and the inventory is saved, so the slice's scrap and hearts (and weapons in F3-048) use one system.

## Scope
- **Items** (`ItemCatalog`, parsed from a JSON asset such as `items.json`): each item has
  - an ID and a display name;
  - a carry limit (0 means unlimited);
  - the pickup prefab;
  - `perPickup`: how many fit in one pickup when dropped (scrap drops as single coins);
  - tags such as `currency` or `heal`.

  Items are data. What an item *does* when taken is the game's job, through the `ItemTaken` event.
- **`Inventory` component:**
  - counts per item ID, with `add` (clamped to the item's limit, returns what fitted), `remove`, `count`, `has`
    and `clear`;
  - `save` and `load`;
  - limits come from the catalog given to `add`.
- **Pickups:**
  - a `Pickup` component with the item, count, pickup radius, magnet radius and magnet speed;
  - a `Collector` component marks the entities that take pickups (the player);
  - `PickupSystem` (UPDATE) moves each pickup towards the nearest collector within its magnet radius, and within
    the pickup radius adds it to the collector's `Inventory`;
  - it publishes `ItemTaken(taker, item, count)` and despawns the pickup;
  - what does not fit stays on the ground.
- **Loot tables** (`LootTables`, parsed from a JSON asset holding several tables):
  - each table has a number of rolls, and weighted entries: an item with a count range, another table, or nothing;
  - `roll(table, random, out)` adds `ItemStack`s to a caller's list, with the caller's `RandomXS128`;
  - nesting is bounded (depth 8) and cycles are refused at parse time.
- **Drops** (`LootSystem`):
  - a `LootDrop` component (table, seed, scatter radius) is rolled when its entity dies (`Died`);
  - `LootSystem.drop(table, random, x, y, z, scatter)` spawns pickups from the item's prefab, split by `perPickup`,
    scattered around the point on a seeded ring;
  - `LootDrop.seed` 0 uses the system's own random, which is seeded at construction.
- **Containers:**
  - a `Container` component (table, seed, opened);
  - `LootSystem.open(entity)` rolls once, spawns the pickups, sets `opened` and publishes `ContainerOpened`;
  - opening is the game's call (touch, or `kit.interaction` in F3-047);
  - the game keeps the opened state in its world flags, because `kit.inventory` may not use `kit.procgen`.
- **Registration:** `InventoryKit.register(registry)` registers `Inventory`, `Collector`, `Pickup`, `LootDrop` and
  `Container`.

## Non-goals
- An inventory screen, drag and drop, crafting.
- Per-instance item properties (durability, affixes).
- Trading.
- Saving pickups left on the ground (outline question 3): they stay until the scene ends and are not saved.

## User-facing behaviour
In Ember Shooter:
- enemies drop scrap: chasers 1, shooters and spreaders 1–2;
- crates and barrels drop 0–2 scrap, or sometimes a heart;
- scrap flies to the player within 3 m and is counted on the HUD ("Scrap 7");
- a dropped heart heals 2 when walked over;
- scrap is saved in the slot and restored on Continue;
- a broken crate stays broken (F3-040), so its loot is not dropped twice.

## API sketch
```java
package dev.ember3d.kit.inventory;

@PublicApi public record ItemDef(String id, String name, int limit, String prefab, int perPickup, List<String> tags) {
    public boolean hasTag(String tag);
}
@PublicApi public final class ItemCatalog {
    public static ItemCatalog parse(JsonValue json, String source);     // {"items": [{...}]}
    public ItemDef get(String id);                                       // throws for an unknown ID
    public boolean contains(String id);
    public List<ItemDef> all();
}
@PublicApi public record ItemStack(String item, int count) { }

@PublicApi public final class Inventory {        // component
    public int add(ItemCatalog catalog, String item, int count);   // returns how many fitted
    public int remove(String item, int count);                      // returns how many were removed
    public int count(String item);
    public boolean has(String item, int count);
    public int size(); public String item(int index); public int countAt(int index);
    public void clear();
    public void save(SaveData into); public void load(SaveData from, ItemCatalog catalog);
}

@PublicApi public final class Collector { }          // component: takes pickups
@PublicApi public final class Pickup {               // component
    public String item = ""; public int count = 1;
    public float radius = 0.8f, magnetRadius = 3f, magnetSpeed = 12f;
}
@PublicApi public final class PickupSystem extends EntitySystem {
    public PickupSystem(World world, EventBus events, ItemCatalog catalog);
}
@PublicApi public record ItemTaken(int taker, String item, int count) { }

@PublicApi public final class LootTables {
    public static LootTables parse(JsonValue json, String source, ItemCatalog catalog);  // {"tables": {...}}
    public boolean contains(String table);
    public void roll(String table, RandomXS128 random, List<ItemStack> out);
}
@PublicApi public final class LootDrop { public String table = ""; public long seed; public float scatter = 0.8f; }
@PublicApi public final class Container { public String table = ""; public long seed; public boolean opened; }
@PublicApi public record ContainerOpened(int entity) { }
@PublicApi public final class LootSystem implements Disposable {
    public LootSystem(World world, EventBus events, PrefabLibrary prefabs, ItemCatalog catalog, LootTables tables,
            long seed);
    public int drop(String table, RandomXS128 random, float x, float y, float z, float scatter);  // pickups spawned
    public boolean open(int container);
    public void dispose();                              // cancels its Died subscription
}

@PublicApi public final class InventoryKit { public static void register(ComponentRegistry registry); }
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** parse the catalog and the tables, add the two systems, put `Collector` and `Inventory` on the
  player and `LootDrop` on enemies; scrap then works.
- **Names:** item, stack, pickup, loot table, container, as in most games.
- **Units:** radii in metres; speed in metres per second.
- **Per-frame calls:**
  - `PickupSystem` walks pickups × collectors (one collector in the slice) without allocating;
  - `LootSystem` allocates only when something drops.
- **Misuse:**
  - unknown items or tables throw with the source and the ID, at parse time when referenced from a table;
  - a negative count throws;
  - an item whose limit is reached is not taken.

## Data model
```json
// items.json
{ "items": [
  { "id": "scrap", "name": "Scrap", "prefab": "prefab.scrap", "perPickup": 1, "tags": ["currency"] },
  { "id": "heart", "name": "Heart", "prefab": "prefab.heart.small", "limit": 0, "tags": ["heal"] } ] }
// loot.json
{ "tables": {
  "chaser": { "rolls": 1, "entries": [ { "item": "scrap", "min": 1, "max": 1 } ] },
  "crate":  { "rolls": 1, "entries": [ { "weight": 3, "item": "scrap", "min": 1, "max": 2 },
                                        { "weight": 1, "item": "heart" }, { "weight": 2 } ] } } }
```
- **Entry fields:** an entry without `item` or `table` drops nothing. `weight` defaults to 1, and `min`/`max`
  default to 1.
- **Save:** an `"items"` list of `{i: id, n: count}` entries.

## Dependencies
`ember.ecs`, `ember.event`, `ember.data` (prefabs), `ember.save`, `kit.common` (`Died`, `Despawn`), libGDX `JsonValue`
and `RandomXS128`. No new library.

## Lifecycle/resource ownership
- `LootSystem` subscribes to `Died` and must be disposed with the scene.
- Pickups are ordinary entities.

## Error handling
- Parse errors name the asset and the entry.
- A `LootDrop` whose table is unknown is logged once and drops nothing, so a bad prefab does not crash a fight.

## Performance considerations
- Pickups are few (tens).
- The pickup system checks distances squared.
- Drops spawn a few entities at a death.

## Worked example
```java
ItemCatalog items = ItemCatalog.parse(assets.get("data.items", JsonValue.class), "data.items");
LootTables loot = LootTables.parse(assets.get("data.loot", JsonValue.class), "data.loot");
world.addSystem(new PickupSystem(world, events, items));
LootSystem drops = new LootSystem(world, events, prefabs, items, loot, worldSeed);
world.add(player, new Collector()); world.add(player, new Inventory());
// an enemy prefab: "LootDrop": { "table": "chaser" } -> it dies, one scrap pickup flies to the player:
// ItemTaken(player, "scrap", 1); inventory.count("scrap") == 1
```

## Acceptance criteria
1. The inventory adds, clamps to limits, removes, saves and loads.
2. Loot tables roll the same items for the same seed; the weights hold over many rolls (within 3% over 10,000);
   nested tables and empty entries work; cycles and unknown IDs are refused.
3. Pickups fly to a collector within the magnet radius, are taken within the pickup radius and publish `ItemTaken`;
   what does not fit stays.
4. `LootDrop` drops on `Died`, split by `perPickup`; containers open once.
5. The pickup system allocates nothing per frame once warmed.
6. Ember Shooter: enemies and crates drop scrap; scrap is counted on the HUD, saved and restored; dropped hearts heal.

## Tests
- `InventoryTest`, `LootTablesTest`, `PickupSystemTest` (with an allocation case) and `LootSystemTest`, in the kit.
- Ember Shooter: `ShooterLootTest` checks that the game's catalog and tables parse, that an enemy's death drops
  scrap the player collects, and that a crate's seeded drop is the same twice. A `RunSessionTest` case checks that
  scrap survives save and resume.

## Risks/open questions
1. Pickups left in unloaded rooms stay as entities until the scene ends (a few, and cheap); revisit if a phone
   profile shows otherwise (I3-590).
2. Crate drops use a seed from the sector's hash, the room and the node, so they are the same after a reload. Enemy
   drops use the run's random, so they differ between reloads (the outline's question 2: the game passes the seed).

## Implementation notes (2026-12-15)
**What was built**
- **`kit.inventory`:** `ItemDef`, `ItemCatalog` (with `of(...)` for code-defined items), `ItemStack`, `Inventory`,
  `Collector`, `Pickup`, `PickupSystem`, `ItemTaken`, `LootTables`, `LootDrop`, `Container`, `ContainerOpened`,
  `LootSystem` and `InventoryKit`.
- **Ember Shooter:**
  - `ShooterLoot` parses `world/items.json` (scrap, heart) and `world/loot.json` (tables `chaser`, `shooter`,
    `crate`), adds the pickup system and the loot system, and seeds each prop's `LootDrop` when its room loads;
  - a dropped heart heals 2 and is not kept;
  - new assets `prefab.scrap`, `prefab.heart.drop` and `material.scrap`;
  - `LootDrop` added to the chaser (1 scrap), shooter and spreader (1–2), and crate and barrel (5:1:3 for 1–2
    scrap, a heart, or nothing);
  - the player has `Inventory` and `Collector`;
  - the HUD shows "Scrap N";
  - `RunSave` writes `run.inventory`, and Continue loads it.

**Checks run (2026-12-15)**
- `gradlew :kits:kit-gameplay:test --tests dev.ember3d.kit.inventory.* --tests ...ArchitectureTest`:
  `InventoryKitTest` 10 tests and architecture 8, 0 failures. The pickup allocation case measured 0 bytes; the
  weights were within 3% over 10,000 rolls.
- `gradlew :games:ember-shooter:core:test`: 28 tests, 0 failures. This includes `ShooterLootTest` (4), and
  `RunSessionTest` checking that scrap survives save and resume.
- `gradlew -q check --continue` exited 0 (220 tests in the changed modules ran again, 0 failures).
- Not run on a device for this task: the HUD line and the scrap pickups are first seen on the phone in I3-550's
  device check.

**Deviations**
- `LootTables.parse` takes the catalog, so unknown items are refused at parse time.
- `LootDrop` and `Container` have a `height`: pickups appear above the entity's origin rather than in the floor.

**Risks:** as listed (pickups in unloaded rooms; enemy drops are not reproducible across reloads).

