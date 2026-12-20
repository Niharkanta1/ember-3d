# F3-093 — The physics shooter: weapons, items, menus and saving

- Status: Implemented 2026-12-20 (I3-970); approved by the developer 2026-12-18 with the rest of Phase 5b's specs
  (F3-076 to F3-094), every proposal as written; the phone run (criterion 5, the save's 5 ms) is still to be made
- Phase: 5b
- Module / package: `games/<name>` (`.weapon`, `.item`, `.ui`, `.save`); names follow F3-091's choice
- Depends on: F3-091, F3-092; F3-045 (stats), F3-046 (inventory, loot), F3-047 (interaction), F3-040 (world
  persistence), F3-051 (menus, settings, sound mix), F3-083 (graphics levels), F3-087 (broken props saved)
- Tasks: I3-970

## Goal
Complete the first version of the game: **4 weapons, about 15 kinds of props, 8 kinds of items, menus and saving**, as
GD3-002 sets out (question 3, approved).

## Scope
- **Weapons** (proposed), each pushing the place differently:
  1. **Blaster** — the start weapon; quick shots, small push.
  2. **Scatter** — five pellets, big push at short range; sends crates and Scuttlers flying.
  3. **Lobber gun** — lobbed grenades with gravity (F3-084) that bounce and explode (F3-088); reach terraces from below
     without line of sight.
  4. **Rail** — slow, pierces, very large push along its line; knocks Bruisers over.
  - Ammo for 2–4, upgrades by stats (F3-045) at the safe place, as Ember Shooter's upgrades (data).
- **Props, about 15 kinds** (proposed): crate, big crate, explosive barrel, oil drum, water barrel (floats), cart
  (rolls), log (cylinder, rolls), rock, boulder (heavy), plank pile (breaks into many), urn (ruins), statue piece
  (ruins), fence segment, pallet, scrap heap (breaks into scrap). Each a prefab with body, health and pieces (F3-087),
  spread by the themes' scatter rules (F3-079).
- **Items, 8 kinds** (proposed): scrap (currency), small repair (health), big repair, shield cell (temporary armour),
  ammo box, grenade pack, gate key (for locked gates, F3-038), upgrade chip. Dropped by enemies and props (loot
  tables), placed by scattering on detours, kept in the inventory (F3-046).
- **Menus** (as F3-051): title (continue, new game, settings, quit), pause, settings (graphics level Low/Medium/High
  and resolution, F3-083; sound mix; controls and touch layout; aim mode and height helpers from F3-075 as the
  developer decides), game over, victory after the boss; the upgrade station at the safe place.
- **Saving** (F3-040's world persistence, as Ember Shooter):
  - the world seed, sector, generator versions (`SectorGenerator.VERSION`, `GroundRule.VERSION`) and each area's
    attempt number;
  - per visited area: cleared or not, broken props (F3-087), taken items, opened gates;
  - the player: health, weapons, ammo, inventory, upgrades, and the area and safe place last reached;
  - saved on entering the safe place, on clearing an area and on quitting; loading puts the player at the last safe
    place. Not saved: the exact place of moved props, live enemies (an uncleared area refills), ragdolls.
  - A save from an older generator version is refused with a message (as Ember Shooter) until a migration is written.

## Non-goals
- More weapons, a shop with prices beyond the upgrades, achievements, cloud saves.

## User-facing behaviour
The player finds weapons and items, upgrades at the safe place, changes the graphics level in settings, quits and
continues later with the world as left: broken crates still broken, taken items gone.

## API sketch
Game code; the shape:
```java
// .weapon
public final class TumbleWeapons { public static void register(WeaponLibrary weapons); }   // from weapons/*.json
// .item
public final class TumbleItems { public static void register(ItemLibrary items); }        // from items/*.json
// .save
public final class ValleySave {                       // on ember.save and F3-040
    public void write(SaveSlot slot, ValleyState state);
    public ValleyState read(SaveSlot slot);           // throws SaveVersionException for old generator versions
}
// .ui
public final class SettingsMenu { }  public final class UpgradeStation { }  public final class Hud { }
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** n/a (game code); weapons, props and items are data.
- **Names:** the game's words; engine words for engine things.
- **Units and conventions:** as the engine.
- **Per-frame calls:** no allocation in the HUD and weapon updates.
- **Cost:** saving writes a few kilobytes, at most 5 ms on the phone, at moments without fighting.
- **Internal state:** n/a.
- **Misuse:** n/a.

## Data model
`weapons/*.json`, `items/*.json`, `loot/*.json`, prop prefabs, `upgrades.json`; the save file (JSON through
`ember.save`) with a version and the fields above.

## Dependencies
As F3-091. Sounds and music: from packs in the register or made by script (as the platformer demos); new packs asked
for first.

## Lifecycle/resource ownership
Saves through `ember.save` only (Android-safe file access, `ARCHITECTURE.md` rule 10).

## Error handling
A corrupt save is reported and kept aside (renamed), a new game offered; an old version as above.

## Performance considerations
Saving at most 5 ms on the phone; loading a save with 12 visited areas at most 50 ms behind the loading screen.

## Worked example
```json
// weapons/scatter.json
{ "damage": 6, "pellets": 5, "spread": 14, "speed": 32, "range": 10, "push": 60, "every": 0.6, "ammo": 24,
  "projectile": "prefab.pellet", "sound": "sfx.scatter" }
```

## Acceptance criteria
1. Four weapons, 15 prop kinds and 8 item kinds work as described; each weapon moves props in its own way (a scripted
   test per weapon).
2. Save, quit, continue: area states, broken props, taken items, the player's state come back; enemies of uncleared
   areas refill.
3. A save from an older generator version is refused with the message.
4. Settings apply at once (graphics level, sound, controls) and persist.
5. Title → new game → boss → victory → title works on desktop and the phone.

## Tests
`WeaponDataTest`, `ItemDataTest`, `ValleySaveTest` (round trip, versions, corrupt file), `SettingsTest`, the full
scripted run on desktop.

## Risks/open questions
1. **The lists are proposals**; the developer may change them in this review.
2. **Lobbed grenades and line of sight:** they reach where shots cannot (F3-075's finding); tuned so they do not make
   the other weapons pointless.

## Implementation notes (I3-970, 2026-12-20)
**Layout** (checked by `TumbleArchitectureTest`): `item` and `save` join the feature packages. `item` knows only the
valley and the kits (ammo and weapons reach the arsenal through its `ItemEffects.Supplies`); `save` knows no other
feature; `weapon` knows neither the items, the HUD, the camera nor the save. The scene's `SalvagerKit` puts the
systems together; `ValleyScene`, `PauseOverlay` and `TitleScene` hold the menus and the saving.

**Weapons** (`weapons/*.json`, read by `TumbleWeapons` into `WeaponKind`s, every value checked and named by file):

| Weapon | Every | Damage | Shots | Speed, range | Push | Ammo | Found from depth |
|---|---|---|---|---|---|---|---|
| Blaster | 0.16 s | 1 | 1 | 40, 30 m | 60 | none | at the start |
| Scatter | 0.6 s | 1 each | 5 pellets in 14� | 32, 10 m | 110 each | 24 | 1 |
| Lobber | 0.9 s | grenade blast 4 | a grenade | lobbed, up to 18 m | blast 220 | 8 | 2 |
| Rail | 1.2 s | 6 | 1, through 4 | 120, 40 m | 450 | 10 | 3 |

- The `Arsenal` system owns the four, their ammo and the held one, and writes the held one into the player's
  `Weapon`. Ammo is charged by the `Weapon.shots` count (one per volley, so the Scatter's five pellets cost one); a dry
  weapon gives way to the Blaster. Switch with Q, the right mouse button, Y or the touch *Gun* button, or 1 to 4.
- Projectiles cannot bounce, so the **Lobber's grenades** are bodies (a sphere of 2 kg, bounce 0.3, with `Health` 1
  and an `Explosive`) thrown by the `Arsenal` through a new trigger of `PlayerAimSystem`. The throw rises 1.2 m +
  0.12 m per metre above the higher of the hand and the point, so far throws arc high and roll little; the fuse is set
  at the throw to the flight plus 0.45 s, and `GrenadeSystem` sets it off. A grenade lands within 1.5 m of its point
  at 8 m. It is not stopped by walls between, which gives it the reach over terraces the spec asks for; its blast is
  F3-088's, a quarter behind walls.
- **Rail:** its hits knock over (stun) enemies that can be stunned from any side (`knocksOver` in the data, the
  Bruiser's stun seconds), through a new `ValleyEnemies.knockOver`.
- Pushing a 3-point crate 5 m away (`SalvagerKitTest.heavierWeaponsPushPropsFurther`, one volley, the crate made
  unbreakable): the Blaster 0.11 m, the Scatter 2.36 m, the Rail 3.99 m.

**Props:** 15 kinds. The crate and explosive barrel of I3-950 and 13 new prefabs: big crate, oil drum (explodes,
`explosion.oil`), water barrel (density 300, floats), cart (low friction, rolls), log (a cylinder lying down), rock,
boulder (heavy), plank pile (many pieces), urn, statue piece, fence segment, pallet and scrap heap (breaks into scrap).
Each has a body, health, a hurtbox and pieces (F3-087), and drops loot by table through `PropBreakSystem`. The themes'
scatter files spread them (the log with `"turn": "none"`, as it lies on its side). They use the box and barrel models
with the themes' materials; models of their own are left to art.

**Items:** the 8 kinds and the three weapons as items, in `items/items.json` (kit F3-046's catalog with the game's
fields: heal, shield seconds and armour, ammo share, grenades, `afterClears`), dropped by `loot/loot.json`'s tables:
- enemies drop by `LootDrop` (Scuttler 1�2 scrap, Lobber 2�3, Bruiser 4�6, the Foreman 30); props by their table,
  one pickup each; the places' and detours' loot entries roll the same tables;
- repairs heal at once (3 and 8); a shield cell takes all damage for 8 s (health's damage multiplier is a whole
  number, so "armour" became 0 for a while instead of a share); an ammo box adds half of each owned weapon's ammo; a
  grenade pack 4 grenades; scrap and chips are kept;
- a cleared area of the home sector leaves `loot.area-cleared` at the salvager's feet, each weapon not yet taken whose
  depth it reaches around them, and the **gate key** once three areas are cleared. The key opens the Foreman's arena
  (`ArenaGate`: barriers on its gates until a key is used, the flag `valley.arena.open`); the dev `--walk` opens it.
  Every one of seeds 1 to 12 has an area of depth 3, so every weapon can be found.

**Upgrades** (`upgrades.json`, F3-045 stats, as Ember Shooter): plating (+3 most health), boots (+10% speed), rifling
(+1 damage), trigger (+20% rate), kick (+30% push) and bandolier (+50% ammo), two or three stacks each, at 12 scrap a
stack rising by 12, and a chip. Bought at the station in the safe place (E, X or the touch *Use* button, kit F3-047's
interaction), whose panel lists the price and what the salvager has.

**Menus.** Title: Continue (with the save's summary), New game, Settings, Quit; a line says why a save cannot be
continued. Pause: Resume, Settings, Quit to title (which saves). Settings (`SettingsMenu`): Graphics (level, the share
of the window drawn 100/75/50%, the debug overlay in dev builds), Sound (the volumes), Controls (aim heights as F3-075's
three modes, the landing marker, change keys, touch layout). `TumbleSettings` keeps the game's values as numbers (an
ordinal, a percentage, an index), so R8's renaming cannot break them; they apply at once and are written on Back.
At no health a *Down* panel takes the salvager back to the safe place with full health (or to the title); the
Foreman's fall shows the victory panel after 2.5 s with the areas cleared and the minutes played; the game goes on.

**Saving** (`ValleySave`, one slot active, in the global `valley.slot`): the seed, `SectorGenerator.VERSION`,
`GroundRule.VERSION`, the sector's attempt, the world's flags (cleared areas, broken props and taken items through
F3-040's `WorldState.capture`, found weapons, the open arena), health, the arsenal, the inventory, the stats, the last
area, the time played and the victory. Saved on entering the safe place, on clearing an area, on opening the arena, on
going on after being down, after buying, on quitting to the title and when the app is suspended; a scripted `--walk`
saves nothing, so a dev run leaves the player's save alone. Continuing puts the salvager at the safe place. Not saved:
moved props, live enemies (an uncleared area fights again), ragdolls, loose pickups.
- *Deviation:* the spec's per-area attempt numbers are one sector attempt (the generator retries the sector, not each
  area); a save whose attempt differs from what this version makes is refused like an older one.
- *Deviation:* a save of other generator versions, or one that cannot be read, is **set aside**: the store cannot
  rename, so a new game moves to the next slot and the old file stays as it was. The title says which.
- A save of the start (seed 7, 1 s in) is 721 bytes and costs 0.10 ms on desktop (median of 30) (`SalvagerKitTest.savingTakesLittleTime`); the
  phone's 5 ms and the 50 ms load are to be measured with I3-980.

**Found on the way.** Items on the detours were skipped: the scatter spawner takes a footprint from a body, and
pickups have none; `ValleyWorld` now gives a pickup without a body a small footprint hovering 0.5 m, as dropped items
do (`SalvagerKitTest.theDetoursHoldItemsHoveringOverTheGround`). A window resized to nothing gave the aim a NaN pointer
ray and stopped the game (I3-950's code); `PlayerAimSystem` now ignores a pointer ray that is not finite.

**Runs.** `gradlew -q build` and the Android release and profile builds pass. The desktop dev run of seed 7 with
`--walk` reaches the arena after 3080 frames through 4 areas, frame median 5.55 ms; the hash of seed 7 is unchanged
(632f9f4032f14ccc). The menus, the station and the panels were not driven on desktop (no input is posted to the
window); the phone run of criterion 5 is still to be made.

**Tests:** `ItemDataTest` (the weapons, items, loot tables the prefabs and scatter files name, upgrades; the spec's
`WeaponDataTest` is part of it), `ValleySaveTest` (round trip, another generator, a damaged file, the victory's
summary), `TumbleSettingsTest` (the spec's `SettingsTest`), `SalvagerKitTest` (the Blaster never dry, a found Scatter's
ammo and the fall back, the Lobber's grenade, the push of each weapon, items that heal, shield and give scrap, what a
cleared area leaves, every seed reaching depth 3, a broken prop staying broken after a save, the kit saved and read
back, the time of a save) and `TumbleArchitectureTest`.

