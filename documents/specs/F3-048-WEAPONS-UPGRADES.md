# F3-048 — Weapons and upgrades

- Status: Outline (2026-12-15); expanded to template depth when I3-550 starts
- Phase: 4
- Module / package: `games/ember-shooter` (the game's rules); kits only if a part proves generic
- Depends on: F3-044 (the game module), F3-045 (stats), F3-046 (inventory, pickups, loot), F3-047 (interaction),
  F3-029 (`Weapon`), GD3-001 ("Weapons", "Upgrades", "The slice's sector")
- Task: I3-550

## Goal
Give the player GD3-001's four weapons and eight upgrades, and the ways to get them — weapon racks, lockers, the
safe room's workbench and the treasure room's free choice — so a run gets stronger as it goes.

## Proposed scope
- **Weapons as data:** Pistol, Rifle, Scatter, Lance as weapon definitions (the `Weapon` fields of GD3-001's table,
  the model held in the hand, a HUD icon); the player holds one; taking another (an interaction) drops the held one
  as a pickup where it stands. The stats bindings are re-based on the new weapon (F3-045).
- **The held weapon shown:** the gun model attached to the player's hand node; on the HUD, its name and icon.
- **Upgrades as data** (`upgrades.json`): ID, name, description, icon, the stat modifiers, stack limit; applied as
  `kit.stats` modifiers with the upgrade's ID as source. An upgrade at its limit is not offered.
- **The upgrade choice UI:** 3 cards (name, description, stack "2/3"), chosen by touch, mouse or gamepad; the game is
  paused while it is open.
- **The workbench** in the safe room: interact to see 3 upgrades drawn from the pool (seeded by the world seed and the
  number of purchases, so the offer does not change by reopening); buy one for scrap (10, then +5 each purchase).
- **The treasure room:** a weapon rack with a weapon the player does not have, and a free choice of 1 upgrade from 3
  (once; a world flag).
- **Lockers** (2 normal rooms a sector, chosen from the room seed): a loot table — a weapon or 5–10 scrap.
- **Scrap drops:** loot tables per enemy and prop (GD3-001, "Loot"); scrap and the price on the HUD.
- **Saved:** the held weapon, upgrades and their stacks, scrap, purchases made, treasure choices taken.

## Owns / uses
- **Owns:** weapon and upgrade definitions, the choice UI, the workbench and rack rules, prices.
- **Uses:** `kit.stats`, `kit.inventory` (scrap, weapon pickups, loot tables, lockers), `kit.interaction`
  (workbench, rack, weapon pickups), `Weapon`.
- **Used by:** F3-050 (the run saves and resets these), F3-053 (the slice).

## Non-goals
- Ammunition and reloading.
- Weapon levels or rarities; active items; more than one held weapon (GD3-001 decision 5).
- Rebalancing enemies (tuned in F3-053).

## Open questions
1. The hand attachment: does the dummy model have a hand node the gun can follow (an attachment API on `Animator` or
   a child entity on a node), or is the gun a separate entity placed each frame? To check when the task starts.
2. Upgrade icons: drawn simply in code (a coloured shape and a letter) for the slice, or images? Proposed: simple
   shapes, no new art.
3. Does the Scatter need its own model (GD3-001 says the rifle with its own material)? Proposed: the material only.
