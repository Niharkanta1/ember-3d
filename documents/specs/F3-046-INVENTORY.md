# F3-046 — Inventory and loot

- Status: Outline (2026-12-15); expanded to template depth when I3-530 starts
- Phase: 4
- Module / package: `kit-gameplay` (`kit.inventory`, new; ARCHITECTURE.md lists it for Phase 4, depending on
  `kit.common`)
- Depends on: F3-027/F3-028 (`kit.common`: `Died`, `Spawner`), F3-040 (world flags, for containers already opened),
  GD3-001 (scrap, hearts, weapon pickups, lockers)
- Task: I3-530

## Goal
Give games items, pickups and loot tables: what an entity carries, what drops when something dies or a container
opens, and how the player picks it up, with the results seeded and saved, so scrap, hearts and weapon pickups in the
slice — and later RPG loot — use one system.

## Proposed scope
- **Items:** item definitions in a JSON asset (`items.json`): ID, name, stack limit, the pickup prefab, tags
  (`currency`, `weapon`, `heal`). Items are data; what an item *does* when used or taken is the game's (an event).
- **`Inventory` component:** stacks of items with counts; add, remove, count, has; a capacity in slots or unlimited.
  Currency is an item (`scrap`).
- **Pickups:** a `Pickup` component (item, count, magnet radius, pickup radius, auto or by interaction) and a system
  that moves nearby pickups towards the player (magnet) and adds them to the taker's inventory; `ItemTaken` event.
- **Loot tables** in JSON (`loot/*.json`): weighted entries (item and count range, or nothing), rolls, nested tables;
  rolled with a `RandomXS128` from a given seed, so a room's crates drop the same after a reload.
- **Drops:** a `LootDrop` component (a table ID) rolled when the entity dies (`Died`), scattering pickups around it.
- **Containers:** a `Container` component (a table, opened once); opening rolls and spawns the pickups; its opened
  state is a world flag (F3-040), so an opened locker stays opened.
- **Persistence:** `Inventory.save`/`load` (item IDs and counts).

## Owns / uses
- **Owns:** item definitions, inventories, pickups, loot tables and rolls, containers' contents.
- **Uses:** prefabs (pickup prefabs), `Died` (drops), world flags (containers), `kit.interaction` for containers
  opened by interacting (F3-047; optional — a container can open on touch too).
- **Used by:** F3-048 (weapon pickups, scrap for the workbench), F3-050 (the run saves the inventory and halves scrap
  on death), Phase 7 equipment.

## Non-goals
- An inventory screen, drag and drop, crafting.
- Items with per-instance properties (durability, rolled affixes); every item of an ID is the same.
- Trading.

## Open questions
1. Item definitions in one `items.json` asset, or each item a prefab with an `Item` component? Proposed: one JSON
   (items are not entities until dropped).
2. Seeding drops: from the room's seed and the dropping entity's node index (stable across reloads), with enemies'
   drops from the spawner's index and count? Proposed: the game passes the seed; the kit only rolls.
3. Pickups that are not taken when their room unloads: lost (proposed, like spent ammo) or saved?
