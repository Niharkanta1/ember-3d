# F3-044 — The game module: Ember Shooter

- Status: Implemented (2026-12-15); approved by the developer 2026-12-15
- Phase: 4
- Module / package: `games/ember-shooter` (`core`, `desktop`, `android`), package `dev.ember3d.games.shooter`; made by
  `gradlew newGame` (F3-007)
- Depends on: F3-007 (`newGame`), F3-054 (the default app icon, I3-505), F3-043 (`demo-world`, the starting point), GD3-001 (the slice's scope, approved
  2026-12-14)
- Task: I3-510

## Goal
Start the first game as a game, not a demo: `games/ember-shooter`, made with the project generator, with
`demo-world`'s world (scenes, rooms, prefabs, rules, save) as its starting point and the slice's sector rules, so the
Phase 4 tasks that follow (weapons, upgrades, boss, run, menus) build on a game that already runs on desktop and
Android.

## Scope
- **Generate** the module: `gradlew newGame -PgameName=ember-shooter -PgamePackage=dev.ember3d.games.shooter
  -PgameTitle="Ember Shooter"`. It writes `games/ember-shooter/{core,desktop,android}`, the launchers from
  `demo-empty`, the module dependency rules (already in `build.gradle`) and the `settings.gradle` entries.
- **Bring `demo-world` over** into `dev.ember3d.games.shooter` (copied, see risk 1): the title, the world scene, the save,
  the walk, the room builder timing, enemy states and animation; the ten rooms, prefabs, materials, models, sounds,
  input bindings and manifest; `world_rooms.py` keeps building the rooms, with an output folder argument so it can
  write into either module. `demo-world` itself is unchanged: it stays the Phase 3 demo.
- **The slice's sector rules** (GD3-001): grid 6, 12–14 rooms including the safe, treasure and boss rooms; the boss
  room deepest and locked by the sector's key; the treasure room a leaf.
- **Three save slots** on the title (GD3-001, "The run"): each slot shows "Continue: seed, rooms visited, play time"
  or "New world"; a filled slot can be deleted with `ConfirmDialog`. The world scene saves into the slot it was
  started from.
- **Renames** for the game: `ShooterGame` (config and options), `ShooterComponents`, `RunScene` (the world scene),
  `RunSave` (a slot's data), `TitleScene`; log tag `shooter`; Android application ID `dev.ember3d.games.shooter`, app name
  "Ember Shooter".
- **Dev options** as in `demo-world` (`--seed`, `--fresh`, `--continue`, `--map`, `--walk`), plus `--slot <1-3>`;
  Android intent extras of the same names in debuggable builds only.
- **Icon:** the Ember3D default icon (F3-054) through the generated launchers; the game's own image later is one
  `games/ember-shooter/icon.png`.
- **Launch scripts:** `run-desktop.bat`, `run-emulator.bat` and `run-phone.bat` accept `ember-shooter` (games are in
  `games/`, not `demos/`).
- **Tests** carried over and adapted: the config test, the golden digest for the new rules (pinned when the rules
  are set), the headless session test, the architecture test (from the template).

## Non-goals
- Any new gameplay: weapons, upgrades, scrap, the boss, the run's rules and menus beyond the title are I3-520 to
  I3-580.
- Extracting `demo-world`'s scene code into a kit (risk 1).
- The phone frame drops (F3-043 risk 6): I3-590.
- New art or sound.

## User-facing behaviour
1. `gradlew :games:ember-shooter:desktop:run` opens "Ember Shooter" at the title: three slots, all "New world" the
   first time.
2. Choosing slot 1's New world starts a world with a random seed in sector (0, 0)'s safe room. The sector has 12–14
   rooms: fights, a key, a treasure room and the locked boss room (the boss itself is a placeholder fight room until
   I3-560).
3. Quitting and starting again: slot 1 shows "Continue — Seed 48211, 9 rooms, 6 min"; Continue resumes as in
   `demo-world`. Slot 2 is still New world.
4. Deleting slot 1 asks "Delete this world? It cannot be undone." and, on Yes, shows New world again.
5. `run-phone.bat ember-shooter` installs and starts the game on the phone, same title and flow with touch.

## API sketch
All in `dev.ember3d.games.shooter` (core), package-private unless stated; the game is an application, so only the entry
points are public.

```java
/** Ember Shooter's configuration (F3-044). */
public final class ShooterGame {
    public static final String NAME = "ember-shooter";
    public static final float CELL = 12f;
    static final int SLOTS = 3;

    /** Dev options; the desktop dev launcher and Android debug intent extras set them. */
    public static final class Options {
        public Long seed;          // null: random
        public int walk;           // rooms to walk by script, 0 = none
        public boolean fresh;      // start a new world in the slot at once
        public boolean resume;     // take the slot's Continue at once
        public boolean map;        // open the full map at start
        public int slot = 1;       // 1..SLOTS
    }

    public static EngineConfig config(boolean devMode);
    public static EngineConfig config(boolean devMode, Options options);   // saveFolder "ember-shooter", saveSlots 3
}

/** The component kits and the game's own components (none yet). */
public final class ShooterComponents implements Consumer<ComponentRegistry> { ... }

final class TitleScene extends Scene {
    TitleScene(Options options);
    TitleScene(Options options, String notice);
}

final class RunScene extends Scene {
    record Start(int slot, Long seed, SaveData data) {
        static Start fresh(int slot, Long seed);
        static Start resume(int slot, SaveData data);
    }
    RunScene(Start start, int walkRooms);
    int save();                     // writes the run's slot; returns the data's size in bytes, -1 on failure
}

/** A slot's run data: the world flags (F3-040) and the game's keys. */
final class RunSave {
    record Slot(int index, SaveData data, String summary) { }
    static Slot read(SaveStore saves, int slot);           // null when empty or unreadable (logged)
    static int write(SaveStore saves, int slot, WorldState state, WorldFlags flags, int sx, int sz, int visited,
            float playSeconds);
    static void delete(SaveStore saves, int slot);
}
```

`WorldWalk`, `TimedRoomBuilder`, `EnemyStates` and `ActorAnimation` come over unchanged apart from their package.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** `ShooterGame.config(devMode)` is all a launcher needs; everything else is the game's own.
- **Names:** the game's words (run, slot); the engine's (scene, config, save store) where they are the engine's.
- **Units and conventions:** metres, seconds, degrees; slots numbered 1–3 on screen and in options, the save store's
  slot indexes 0–2 inside `RunSave` only.
- **Per-frame calls:** as `demo-world`'s scene (checked there); nothing added per frame.
- **Cost:** `RunSave.read` reads a file (title only); `write` writes one (events and timers, not per frame).
- **Internal state:** none handed out.
- **Misuse:** a slot outside 1–3 in options fails config validation ("slot must be 1 to 3 (was 4)"); a save from a
  newer generator returns to the title with a notice, as in `demo-world`.

## Data model
- **Rules** `world/rules.json`: as `demo-world`'s with `"grid": 6, "rooms": [12, 14]`; the same modules, specials
  (boss deepest locked `key.boss`, treasure leaf) and pieces.
- **Save:** slot n (store index n − 1) holds the world flags (seed, generator version, rooms, doors, keys) and
  `run.sx`, `run.sz`, `run.visited`; `SlotMeta("run", playSeconds, "Seed 48211, 9 rooms")`. The next tasks add their
  keys under `run.`.
- **Manifest:** `demo-world`'s 47 assets, IDs unchanged.

## Dependencies
`ember-core`, `kits/kit-gameplay` (as `demo-world`); `ember-desktop`, `ember-devtools`, `ember-android` for the
launchers. No new library.

## Lifecycle/resource ownership
As `demo-world`: the scene owns its systems, streamer, rooms, map and HUD, disposed on exit (after a save); assets
are the global group, loaded at start.

## Error handling
- An unreadable slot is shown as "Damaged save" (not Continue) with Delete available; the cause is logged.
- A newer save: back to the title with "This save is from a newer version" (as `demo-world`).
- An older generator version: rooms reset with the notice (F3-040).

## Performance considerations
Same as `demo-world` with a smaller sector (12–14 rooms instead of 16–22): generation and loading per sector drop by
about a third. No new per-frame work.

## Worked example
```powershell
.\gradlew.bat newGame -PgameName=ember-shooter -PgamePackage=dev.ember3d.games.shooter -PgameTitle="Ember Shooter"
.\gradlew.bat :games:ember-shooter:desktop:run --args="--slot 2 --seed 7 --fresh"
```
Slot 2 starts seed 7; the log shows "Generated sector (0, 0): 13 rooms"; quitting writes `~/.ember3d/ember-shooter/
slot1.json` (store index 1).

## Acceptance criteria
1. `games/ember-shooter` exists as generated by `newGame`, builds on desktop and Android (debug and R8 release), and
   passes the module dependency rules.
2. The title shows three slots; New world, Continue and Delete work per slot, on desktop and on the phone.
3. A sector follows the slice's rules: 12–14 rooms with safe, treasure and a locked boss room (a test over 200 seeds).
4. The world plays as in `demo-world` (fights, keys, doors, map, deaths, autosave, resume), checked by the carried-over
   headless session test and a run on the phone.
5. `demo-world` is unchanged and its tests still pass.
6. The launch scripts start `ember-shooter`.
7. `gradlew check` passes.

## Tests
- `ShooterGameTest`: config (components, save folder, 3 slots, first scene the title), manifest paths, rules parse,
  every prefab spawns, the input bindings.
- `ShooterRulesTest`: 200 seeds → 12–14 rooms, one safe, one treasure (a leaf), one boss (deepest, locked, its key in
  another room).
- `ShooterGoldenTest`: seed 7's sector (0, 0) digest, pinned.
- `RunSessionTest`: the headless walk, save to slot 2, resume from slot 2 (as `WorldSessionTest`), and slots 1 and 3
  untouched.
- `RunSaveTest`: write, read, delete per slot; a damaged slot reads as null.
- `ArchitectureTest` (template).
- Manual: desktop and phone runs, the three slots.

## Risks/open questions
1. **Copy, not extract** (as F3-043 risk 1): about 1,500 lines of `demo-world` are copied. Extraction into a kit
   would wait until Phase 4 shows what is generic; the copy lets `demo-world` stay a stable demo. Proposed: copy.
2. **Package name:** `dev.ember3d.games.shooter`. The approved `dev.ember3d.shooter` was refused by `newGame`, which
   allows only `dev.ember3d.demo.*` inside the engine's namespace. On 2026-12-15 the developer chose to allow
   `dev.ember3d.games.*` for the repository's own games, and `newGame`, its test and F3-007 were changed to match.
   The application ID follows the package.
3. **`world_rooms.py` output folder:** proposed a `--out` argument, keeping the default for `demo-world`.

## Implementation notes (2026-12-15)
**What was built**
- **Generated** with `gradlew newGame -PgameName=ember-shooter -PgamePackage=dev.ember3d.games.shooter
  -PgameTitle="Ember Shooter"`. The package and the change to `newGame` are described in risk 2.
- **Class names:** the generator named the classes `EmberShooterGame` and `EmberShooterComponents`. They were renamed
  to the spec's `ShooterGame` and `ShooterComponents`, and the generated `MainScene` was replaced.
- **Copied from demo-world** (renamed into the game's package; demo-world itself is unchanged):
  - code: `RunScene` (was `WorldScene`), `RunSave` (was `WorldSave`), `TitleScene`, `WorldWalk`,
    `TimedRoomBuilder`, `EnemyStates`, `ActorAnimation`;
  - tests: `HeadlessRun`, `ShooterGameTest`, `ShooterGoldenTest`, `RunSessionTest`;
  - all 47 assets with unchanged IDs. `ART-CREDITS.txt` lists their sources.
- **Rules:** `"grid": 6, "rooms": [12, 14]`.
- **Slots:**
  - `RunSave.read` returns a `Slot` with its state (empty, OK, damaged, too new), summary and play time.
  - The save keys are `run.sx`, `run.sz` and `run.visited`; `SlotMeta("run", playSeconds, "Seed 7, 9 rooms")`.
  - `RunScene.Start(slot, seed, data, playSeconds)`: play time carries on from the saved slot.
- **Title:**
  - one entry per slot: "Slot 2:  Continue  (Seed 7, 9 rooms, 6 min)", "New world" or "Damaged save";
  - a filled slot opens Continue, Delete and Back under a heading naming the slot;
  - Delete asks "Delete this world? It cannot be undone." with Keep focused.
- **Dev options:** `--slot` was added on desktop. Android debug builds take the extras `slot`, `seed`, `walk`,
  `fresh`, `continue` and `map`.
- **Launch scripts:** `run-desktop.bat`, `run-emulator.bat` and `run-phone.bat` look in `games\` when the name is a
  game, and read the app ID from the module's `emberApp` block.
- **`worldRooms`:** `world_rooms.py` already takes its output folder as an argument (`worldRooms` passes the module's
  `assets`), so the game's copy of the task needed no script change.

**Checks run (2026-12-15)**
- `gradlew -q check assembleDebug :games:ember-shooter:android:assembleRelease --continue` exited 0. The XML reports
  total 1,077 tests, 5 skipped, 0 failures. After the two title fixes below, the game's tests were run again:
  21 tests, 0 failures, as listed here.

  | Test class | Tests |
  |---|---|
  | `ArchitectureTest` | 6 |
  | `ShooterGameTest` | 6 |
  | `RunSaveTest` | 4 |
  | `RunSessionTest` | 3 |
  | `ShooterRulesTest` | 1 |
  | `ShooterGoldenTest` | 1 |

- **Golden digest**, seed 7: sector (0, 0) is `7b7f612546a9f635` (14 rooms), (1, 0) is `8951aa2244d8eb97`, and
  (0, 1) is `96fca7779b90727`.
- **Phone** (debug APK), screenshots `F3-044-phone-*.png`:
  - the title with three empty slots;
  - New world in slot 2; after leaving the app, slot 2 showed Continue while slots 1 and 3 stayed empty;
  - Delete with its confirmation, after which slot 2 was New world again;
  - seed 7 started in slot 1 through the debug extras, then Continue after a restart: "Slot 1:  Seed 7, 1 room,
    under 1 min", and the world resumed;
  - frame times as in demo-world.
- **Desktop:** the window opens with the fox icon, and the log shows the title scene with no errors. Window captures
  came out blank for both ember-shooter and demo-world in this session, so no desktop screenshot was taken (risk 4).

**Findings**
- **The boss room's depth.** On the 6 × 6 grid, "deepest" (F3-038) attaches the 2 × 2 boss room to the deepest room
  that has space for it. Over 600 sectors (seeds 1–200, three sectors each):
  - in 269, the boss is in the deepest room;
  - in 331, it is 1 to 6 rooms shallower;
  - in 18 (3%), it is at depth 1, right next to the safe room.

  `ShooterRulesTest` therefore checks what the generator guarantees: one boss room, locked by `key.boss`, with the key
  in another room. For I3-560 (the boss): consider a minimum depth for specials (a generator change and a version
  bump) or other rules.
- **Two title fixes after the first phone run:** "1 rooms" became "1 room", and the slot menu now names its slot.
- `ConfirmDialog` pads in pixels rather than dp, so on the phone it looks cramped. It is an engine widget; left for
  I3-580 (menus).

**Deviations**
- **Package:** `dev.ember3d.games.shooter`, chosen by the developer; see risk 2.
- **`RunSave.read`:** returns a `Slot` with a state rather than null, so the title can show "Damaged save".
- **`RunScene.Start`:** also carries the play time.
- **`world_rooms.py`:** no `--out` argument was needed (see above).

**Risks**
1. The copied scene code (risk 1 above) now exists twice; extraction waits for Phase 4's later tasks.
2. Saves are kept under `ember-shooter`; demo-world's saves are separate.
3. The boss-depth finding above.
4. No desktop screenshot this session. The capture tool returned blank images for both apps; the window and log were
   checked instead.

