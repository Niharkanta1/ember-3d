# F3-048 — Weapons and upgrades

- Status: Implemented (2026-12-15; phone check done); expanded 2026-12-15 when I3-550 started; approved under the developer's approval for the session,
  2026-12-15: "dont stop for my approval proceed with default approval for this session")
- Phase: 4
- Module / package: `games/ember-shooter` (the game's rules); one kit change in `kit.inventory`, where a pickup
  radius of 0 means taken only by the game
- Depends on: F3-044 (the game module), F3-045 (stats), F3-046 (inventory, pickups, loot), F3-047 (interaction),
  F3-029 (`Weapon`), GD3-001 ("Weapons", "Upgrades", "The slice's sector")
- Task: I3-550

## Goal
Give the player GD3-001's four weapons and eight upgrades, and the ways to get them:
- weapon racks;
- lockers;
- the safe room's workbench;
- the treasure room's free choice.

So a run gets stronger as it goes.

## Scope
- **Weapons as data** (`world/weapons.json`): Pistol, Rifle, Scatter and Lance, each with the `Weapon` fields of
  GD3-001's table, the held model and its outline colour.
  - The player holds one. Taking another (an interaction) drops the held one as a weapon pickup where the player
    stands.
  - Equipping writes the weapon's fields, then re-bases the weapon attributes (F3-045), so upgrades apply to
    whatever is held.
- **The held weapon shown:** the gun model on a child entity of the player, in front of the right shoulder (the
  dummy has no hand node; outline question 1). The HUD shows the weapon's name.
- **Upgrades as data** (`world/upgrades.json`):
  - each has an ID, name, description, stack limit and stat modifiers;
  - taking one adds its modifiers with the source `upgrade.<id>`, so its stack count is
    `count(source) / modifiers`;
  - an upgrade at its limit is not offered.
- **The choice UI** (`UpgradeChoice`):
  - up to 3 entries in a `MenuList` (name, stack "1/3", what it does, and the price when bought);
  - chosen by touch, mouse or gamepad; Back closes it without choosing;
  - the game is paused while it is open.
- **The workbench** (`Workbench_Decorated`, in each sector's safe room):
  - interact to see 3 upgrades drawn from the pool, seeded by the world seed and the number of purchases, so
    reopening shows the same offer;
  - buying one costs scrap: 10, then +5 for each purchase.
- **The treasure room:**
  - a weapon rack with a weapon the player does not hold (seeded by the sector);
  - an upgrade cache with a free choice of 1 upgrade from 3, taken once per sector (a world flag);
  - the weapon rack's pickup stays taken (a world flag).
- **Lockers** (`Locker`):
  - in 2 normal rooms a sector, chosen from the sector's hash;
  - interact to open: the loot table `locker` drops a weapon (1 in 3) or 5–10 scrap;
  - an opened locker stays opened (a world flag).
- **Saved:** the held weapon (`run.weapon`), the number of purchases (`run.purchases`), and the upgrades (the stats
  modifiers, F3-045). Scrap is saved since F3-046, and the station flags are in the world flags.

## Non-goals
- Ammunition and reloading.
- Weapon levels or rarities; active items; more than one held weapon (GD3-001 decision 5).
- Upgrade icons: the cards are text (outline question 2: no new art).
- A Scatter model of its own: the rifle with an orange outline (outline question 3).
- Saving weapons dropped on the ground: like other pickups, they are gone after a reload (F3-046 risk 1).

## User-facing behaviour
- **Workbench:** walk to it in the safe room, and the prompt says "E  Upgrade (scrap 12)". Interacting pauses the
  game and shows 3 upgrades with the price, such as "Quick Hands  0/3 - fire rate +20% - 10 scrap". Buying one
  without enough scrap shows "Not enough scrap"; Back closes the menu.
- **Treasure room:** a rack holds a weapon ("Take Rifle"); taking it drops the held weapon. A cache gives a free
  upgrade once.
- **Lockers:** in two rooms, "Open locker" drops scrap or a weapon.
- **HUD:** "Health 6/6 | Scrap 12 | Pistol | Rooms 3".

## API sketch (game code, package-private)
```java
record WeaponDef(String id, String name, String model, String outline, float rate, float speed, int damage,
        float range, float knockback, float spread, int count, float arc, int pierce) { }
final class ShooterWeapons {
    static ShooterWeapons parse(JsonValue json, String source);
    WeaponDef get(String id); List<WeaponDef> all();
    void equip(World world, int player, String id);   // fields, rebase, held model, Held.weapon
    String held(World world, int player);
}
record UpgradeDef(String id, String name, String description, int limit, List<Modifier> modifiers) { }
final class ShooterUpgrades {
    static ShooterUpgrades parse(JsonValue json, String source);
    int stacks(Stats stats, String id); boolean atLimit(Stats stats, String id);
    List<UpgradeDef> offer(RandomXS128 random, Stats stats, int n);   // distinct, not at limit
    void take(Stats stats, String id);
}
final class Stations implements Disposable {        // workbench, rack, cache, lockers: placed on RoomLoaded
    static int price(int purchases);                // 10 + 5 x purchases
}
final class UpgradeChoice extends Table { ... }     // the menu over the game
```
- The kit change: `Pickup.radius` 0 means the pickup is never taken on touch; the game takes it.

## API review
Game code only, beyond the one-line kit change. The rules for stations are in one class so the run scene stays a
composition.

## Data model
```json
// weapons.json
{ "weapons": [ { "id": "rifle", "name": "Rifle", "model": "model.gun.rifle", "outline": "#7fd0ffff",
                 "rate": 11, "speed": 22, "damage": 1, "range": 20, "knockback": 0.4, "spread": 5 } ] }
// upgrades.json
{ "upgrades": [ { "id": "quick-hands", "name": "Quick Hands", "text": "fire rate +20%", "limit": 3,
                  "modifiers": [ { "stat": "weapon.rate", "multiply": 0.2 } ] } ] }
```
Save: `run.weapon` (ID) and `run.purchases` (int); the station flags are `shooter.<kind>.<sx>.<sz>[.<room>]`.

## Dependencies
`kit.stats`, `kit.inventory`, `kit.interaction`, `kit.combat` (`Weapon`), `ember.ui` (`MenuList`); no new library.
The models come from the developer's art pack (`assests/gltf`, KayKit prototype bits, CC0), copied into the game.

## Lifecycle/resource ownership
- Stations are spawned with their room and destroyed when it unloads (`RoomUnloading`).
- The held gun is destroyed with the scene.

## Error handling
- Data errors name the asset and the entry.
- An unknown saved weapon falls back to the pistol, with a log line.

## Performance considerations
Placement runs once per room load; per frame, only the interaction system and the HUD text.

## Worked example
Seed 7: the safe room's workbench offers Quick Hands, Piercing and Vitality. With 12 scrap the player buys Quick
Hands: scrap 2, Pistol rate 7.2, the next price 15. In the treasure room the rack holds the Rifle; taking it drops
the Pistol and the Rifle fires at 13.2 (11 × 1.2).

## Acceptance criteria
1. The four weapons' fields match GD3-001; equipping keeps upgrades (rate × 1.2 on every weapon).
2. The eight upgrades apply as GD3-001 says, respect their limits, and are not offered at their limits.
3. The workbench's offer is the same when reopened; the price is 10 + 5 × purchases; it refuses without enough
   scrap.
4. The treasure rack's weapon is not the held one; the cache gives one free upgrade per sector; lockers open once and
   stay opened after a reload.
5. The held weapon, purchases and upgrades survive save and Continue.
6. The phone shows the workbench, the prompt, the choice menu and the held gun (screenshots).

## Tests
- `ShooterWeaponsTest`: the data matches GD3-001, equip and rebase, the held model, and swapping drops the old
  weapon.
- `ShooterUpgradesTest`: every upgrade's effect, limits, and the offer leaving out what is at its limit.
- `StationsTest` (headless run):
  - the safe room has a workbench, with the same offer twice and the price rising;
  - the treasure room has a rack whose weapon is not the held one, and a cache once;
  - 2 lockers in a sector, which open once.
- `RunSessionTest`: weapon and purchases survive resume.

## Risks/open questions
1. Station positions are fixed points in the safe and treasure rooms, and in lockers' rooms a free corner chosen from
   the module's walls. A module edited later could cover them; `StationsTest` checks that each station is clear of
   the room's colliders.
2. The held gun's offset is tuned by eye on the phone.

## Implementation notes (2026-12-15)
**What was built**
- **Data:**
  - `world/weapons.json` (4 weapons) and `world/upgrades.json` (8 upgrades);
  - weapon items in `items.json` (limit 1, tag `weapon`);
  - loot tables `locker` (1 in 3 a weapon from `weapon`, otherwise 5–10 scrap) and `weapon` (rifle, scatter,
    lance).
- **Prefabs:** `gun-<id>` (the held models), `weapon-<id>` (the ground pickups: `Pickup` radius 0 and
  `Interactable` "Take X"), `workbench`, `cache`, `rack` and `locker`.
- **Models:** seven KayKit models copied from the developer's art folder and credited in `ART-CREDITS.txt`.
- **Code:**
  - `ShooterWeapons`, which equips a weapon and re-bases the weapon attributes; the held gun is a child entity of
    the player at local (-0.45, 1.05, 0.35);
  - `ShooterUpgrades`;
  - `Stations`: the workbench, rack, cache and lockers placed on `RoomLoaded` and removed on `RoomUnloading`,
    `Interacted` handling, prices and world flags;
  - the choice menu in `RunScene.openShop` (a `MenuList` over the paused game; pause and map are ignored while it
    is open);
  - `RunSave.Carry` replaces the separate stats and inventory parameters and adds `run.weapon` and
    `run.purchases`;
  - the HUD shows the held weapon's name.
- **Kit changes found here:**
  - `Pickup.radius` 0 means the pickup is never taken on touch;
  - `StatsSystem` writes a re-based attribute even when its value is unchanged. Without this, a weapon swap where
    the upgraded value equals the old one (damage 2 → 2) left the new weapon's base in the field. `StatsTest`
    covers it.

**Checks run (2026-12-15)**
- `gradlew :kits:kit-gameplay:test :games:ember-shooter:core:test`: all pass, including `WeaponsUpgradesTest` (8
  tests):
  - the weapons match GD3-001; equipping keeps upgrades (rifle 13.2, lance damage 6);
  - every upgrade's effect; limits and offers;
  - the workbench: a stable offer, prices 10/15/20, and a refusal without scrap;
  - the treasure rack: not the held weapon, and the flag is set when taken; the cache gives one free upgrade;
  - 2 locker rooms a sector, and a locker opens once;
  - the weapon and purchases survive a reload.
- `gradlew -q check :games:ember-shooter:android:assembleDebug --continue` exited 0 (236 tests in the changed
  modules ran again, 0 failures).

**Device check (2026-12-15, the project's phone, seed 7, debug build): criterion 6 met, 60 FPS.**
Screenshots: `F3-048-phone-workbench.png` (workbench, prompt, held gun) and `F3-048-phone-menu.png` (the menu).
Buying without scrap is refused with "Not enough scrap: 10 needed"; Back closes the menu and the game goes on.
The check found five faults, all fixed:
- The workbench stood inside a pillar, out of the prompt's reach. All stations moved (workbench (2.2, -2.2), rack
  (-3.6, 1.2), its weapon (-3.6, 0.3), cache (3.6, 1.2)); `stationsStandClearOfEveryOtherCollider` covers it and
  fails with the old position.
- The workbench faced away from the room; it is now turned to the middle.
- The "Use" button covered the minimap; it is 60 dp lower.
- The menu's "Back" had no text. The cause was in the kit: `MinimapWidget` began clipping without flushing the batch,
  so the text drawn just before it was clipped away. It now flushes first (`MinimapWidgetTest`).
- The station's prompt was drawn over the menu; it is hidden while the menu is open.

Not seen on the phone: the treasure room (rack, cache), a locker, and a paid purchase. Tests cover their rules and
that they stand clear of other colliders.

`CombatAllocationTest` began to fail in every run on 2026-12-15 (80 to 256 bytes over 1,000 steps), also on commits
from before this phase's kit work (`efc9ba2`). With `-Xint` and with `-XX:TieredStopAtLevel=1` it measures 0 bytes
(3 runs each), so the bytes are the JIT's and not the kit's. Its limit is now under 1,000 bytes over 1,000 steps.

**Deviations**
- The cache uses the plain `Workbench` model with a gold outline.
- Lockers are only in single-cell normal rooms, in a corner with no prop within 1.8 m.
- The rack's weapon is chosen when the room loads, so it can differ after a reload if the held weapon changed.

**Risks:** the risks above; weapons dropped on the ground are lost on a reload.

