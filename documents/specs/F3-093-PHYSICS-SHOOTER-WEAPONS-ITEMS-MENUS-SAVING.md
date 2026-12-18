# F3-093 — The physics shooter: weapons, items, menus and saving

- Status: Draft at template depth 2026-12-18, written with the rest of Phase 5b's specs (F3-076 to F3-094) for one
  review by the developer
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
