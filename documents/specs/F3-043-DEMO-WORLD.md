# F3-043 — demo-world: the Phase 3 exit demo

- Status: Implemented (2026-12-14)
- Phase: 3
- Module / package: `demos/demo-world` (`core`, `desktop`, `android`), package `dev.ember3d.demo.world`; room
  sources in `assets-src/blender/world_rooms.py`; no engine or kit API change planned
- Depends on: F3-035 to F3-042; spike S3-08 (budgets); F3-033 (`demo-arena`'s player, enemies and weapons); F3-037
  (the Blender add-on, which exports the rooms)
- Task: I3-470

## Goal
Show the Phase 3 exit gate on desktop and Android: a world generated from a seed, explored across several sessions,
with cleared rooms, opened doors, taken keys and destroyed props kept, and S3-08's budgets measured on the desktop,
the API 23 emulator and the phone.

## Scope
- **Room modules (open question 2): ten, authored in Blender with the add-on.**
  - A script, `assets-src/blender/world_rooms.py`, run with `blender --background --python`, builds each room as a
    Blender scene with the add-on's properties (F3-037): floor, walls with 3 m door gaps, pillars, KayKit prototype
    props (`demo-arena`'s models), enemy spawners with `waitFor: "room.fight"`, sockets on the room's edges. It exports
    each through the add-on's own export function, so the add-on's checks run on every room.
  - Modules (cells of 12 m; sockets are door gaps):

    | Module | Role | Size | Sockets | Weight | Contents |
    |---|---|---|---|---|---|
    | `room.safe` | safe | 1×1 | 4 | — | a lamp, no spawners |
    | `room.cross` | normal | 1×1 | 4 | 1 | 4 pillars, 2 chasers |
    | `room.corridor` | normal | 1×1 | 2 (opposite) | 2 | barrels, no fight |
    | `room.corner` | normal | 1×1 | 2 (adjacent) | 1 | crates, 1 shooter |
    | `room.tee` | normal | 1×1 | 3 | 1 | cover blocks, 2 chasers, 1 shooter |
    | `room.hall` | normal | 2×1 | 4 | 1.5 | a row of pillars, 3 chasers, 1 spreader |
    | `room.yard` | normal | 2×2 | 6 | 0.7 | barrels, low walls, 4 chasers, 2 shooters |
    | `room.nook` | normal | 1×1 | 1 | 0.5 | barrels, no fight (a dead end) |
    | `room.boss` | boss | 2×2 | 1 | — | the boss fight: 2 spreaders, 2 shooters, chasers |
    | `room.treasure` | treasure | 1×1 | 1 | — | a health pickup on a plinth |

  - The exported `.gltf`/`.bin` files and the generated `rooms/modules.json` are committed (the demo builds without
    Blender); a Gradle task `worldRooms` (opt-in, the same `-Pblender` / `BLENDER` as `blenderCheck`) regenerates
    them.
- **Rules** (`assets/world/rules.json`): grid 8, 16–22 rooms a sector, boss deepest behind `key.boss`, treasure on a
  leaf; door, locked-door, cap and exit pieces as prefabs (`prefabs/door.json` … from KayKit walls).
- **Gameplay (open question 1): copied from `demo-arena`, not extracted.** The player, the three enemy prefabs, the
  bolts, `EnemyStates`, `ActorAnimation`, sounds and particles are copied into the demo (about 300 lines and the
  prefab and sound files). Extraction into kits waits for the Phase 4 game, which will show which parts are generic;
  a follow-up is noted in the plan.
- **Scenes:**
  - **`TitleScene`:** Continue (when a slot exists; shows the seed and rooms visited), New world (a random seed, or a
    typed seed on desktop), Quit.
  - **`WorldScene`:** streams the world around the player (F3-039), with rooms, doors, fights and keys (F3-041),
    the corner minimap and the full map on `M` / a map button (F3-042), a health bar, and a debug overlay
    (`F3`/three-finger tap) with generation time, rooms loaded, render calls, frame time and save size.
  - **Navigation:** the flow field (`navgrid`) is rebuilt for the room the player is in when a fight starts, from the
    room's colliders; enemies outside the player's room stay idle.
- **Persistence:** one save slot through `SaveStore` (F-0xx save system) holding `WorldFlags` (F3-040) and the
  player's last safe room. The game saves when a room is cleared, a key is taken, on pause or quit, and every
  60 s. Continue resumes from the save (`WorldState.resume`); a death sends the player to the safe room
  (`Rooms.safeRoomPosition`, GD3-001) with full health; an unfinished fight is aborted (`abortFight`).
- **Destroyed props:** barrels and crates have `Health`; destroyed ones stay destroyed (F3-040's liveness tracking).
- **Measurements** (the exit gate; written into the spec's implementation notes and `README.md`):

  | Budget (S3-08, approved) | How it is measured |
  |---|---|
  | generation under 2 ms a sector on the phone | the `SectorGenerated` event's time, logged, max over a run |
  | no frame over budget while streaming | the frame-time histogram of the debug overlay during a scripted walk across sector edges |
  | a save after 50 rooms under 4 KB | the slot's size after a run that visits 50 rooms (a dev launcher option walks the player through rooms) |
  | render calls under 250 in a room on the phone | the overlay's render calls in the yard and boss rooms |

- **Fill cost** (F3-036: the phone is limited by pixels filled at the game camera): measured on the phone as frame
  time in the yard room. If it is over budget, the demo first tries a smaller shadow map (an existing setting); a
  render scale below 1 needs an engine change, so it would be proposed as its own task, not added here.
- **Dev launcher** (desktop): `--seed <n>`, `--walk <rooms>` (the scripted walk for measurements: it teleports the
  player to the middle of each next room, through the layout, and kills the room's enemies), `--fresh` (ignores the
  slot).
- Screenshots on desktop, the emulator and the phone (`tools/dev-scripts`), cropped, next to this spec (`F3-043-*.png`).

## Non-goals
- New engine or kit features (anything missing is reported, not added here).
- Art beyond KayKit prototype pieces; music; a story; balance.
- A seed typed on Android (New world uses a random seed there).
- Extracting `demo-arena`'s gameplay into kits (a Phase 4 follow-up).

## User-facing behaviour
1. Title: "New world" → a seed, the safe room, the corner map showing it.
2. Walk into a room: doors slide down; in a fight room they shut, enemies wake, the room is cleared when they die;
   the minimap fills the room in.
3. Find the key in a room, take it; the boss door unlocks; the boss room's fight.
4. Shoot barrels; leave, quit, Continue: the same world, cleared rooms stay cleared, open doors stay open, the
   barrels stay broken, the map shows the same rooms.
5. Die: back in the safe room, full health; the unfinished room fights again on return.
6. Cross a sector edge through an exit: the next sector streams in without a hitch.

## API sketch
No public API: the demo's classes are package-private apart from the launchers.
```
demos/demo-world/core/src/main/java/dev/ember3d/demo/world/
    WorldDemo.java            the GameConfig: components, first scene, assets
    WorldComponents.java      component registration (common, combat, ai, character, procgen kits)
    TitleScene.java           continue / new world / quit
    WorldScene.java           streamer, rooms, map, player, camera, HUD, save points
    WorldSave.java            slot read/write, autosave timer, the safe-room respawn
    WorldWalk.java            the dev launcher's scripted walk (measurements)
    EnemyStates.java          copied from demo-arena
    ActorAnimation.java       copied from demo-arena
demos/demo-world/core/assets/
    manifest.json, input.json
    world/rules.json
    rooms/*.gltf, *.bin, modules.json      exported by world_rooms.py
    prefabs/*.json, models/, sounds/, materials/
assets-src/blender/world_rooms.py
```

## API review (`CODING_GUIDELINES.md`, "API design")
- The demo uses only public kit and engine API (an `ArchitectureTest` checks the imports, as in `demo-arena`).
- Anything the demo has to work around in the engine is listed in the implementation notes as a finding.

## Data model
- The save slot: `WorldFlags` (seed, generator version, room, exit and key flags; F3-040) plus `demo.safe` (the last
  safe room's key) and `demo.health`.
- The rules and modules are assets; changing them changes layouts, so `rules.json` keeps `"version": 1` and a golden
  digest test pins the demo world's first sectors.

## Dependencies
- `ember-core`, `kit-gameplay` (common, combat, ai, character, procgen); libGDX and gdx-gltf as in the other demos.
- Blender 5.3.1 only to regenerate rooms (opt-in task); nothing new to download.

## Lifecycle/resource ownership
- `WorldScene` owns the streamer, rooms, map and their subscriptions and disposes of them on exit; assets through
  the asset manager as in the other demos.
- A save is written before the scene exits (quit, back to title, Android pause).

## Error handling
- A slot that cannot be resumed (`ProcgenException`: newer generator, missing header) shows "This save is from a newer
  version" on the title and offers New world; the slot is not deleted.
- `ROOMS_RESET` (an older generator) resumes with rooms reset and shows a one-line notice.
- A room that fails to load (missing asset) is logged by the streamer and skipped (F3-039), and the demo continues.

## Performance considerations
- Budgets as above. Generation was 0.02–0.9 ms a sector in S3-08; loading a sector on the phone was 57 ms, spread by
  the streamer's 4 ms frame budget.
- The flow field is rebuilt for one room (at most 24 × 24 m at a 0.5 m step) when a fight starts, not each frame.

## Worked example
`--seed 7 --walk 50` on desktop: the demo starts a fresh world with seed 7, walks the player through 50 rooms across
three sectors, clearing each; the log shows `generated sector (1, 0) in 0.31 ms`; on exit the slot is about 1.3 KB.
Started again without `--fresh`, Continue puts the player in the last safe room; the map shows 50 visited rooms.

## Acceptance criteria
1. A world is generated from a seed; the same seed gives the same world on desktop and Android (a golden digest test
   and the digest shown in the overlay on each device).
2. Across at least two sessions (quit and Continue), cleared rooms, opened doors, taken keys and destroyed props are
   kept, and the map shows the same rooms (a headless test and a manual run on the phone).
3. Generation under 2 ms a sector on the phone; a save after 50 rooms under 4 KB; render calls under 250 in a room on
   the phone; no frame over budget while crossing a sector edge on the phone, measured and recorded.
4. The ten rooms are exported by the add-on from `world_rooms.py` and load without problems (`BlenderExportTest`-style
   load test of every room in the demo's assets).
5. The demo runs on desktop, the API 23 emulator and the phone (screenshots: title, a fight, the full map, a resumed
   world).
6. `gradlew check` passes; the Android build (debug and R8 release) builds.

## Tests
- `WorldDemoTest`: config, components and first scene; every room module and prefab loads; the rules parse.
- `WorldGoldenTest`: the layout digest of seed 7's sectors (0, 0), (1, 0) and (0, 1) for `VERSION` 1.
- `WorldSessionTest` (headless, no GL: the streamer with a counting room builder as in F3-039's tests, the demo's
  real rules and modules): walk through rooms with `WorldWalk`, clear them, destroy a barrel, save, build a new
  session from the slot, check rooms, doors, keys, props and map are the same; a save after 50 rooms under 4 KB.
- `ArchitectureTest`: demo imports only public API.
- Manual on devices: criteria 3 and 5, with the dev scripts.
- Commands: `gradlew -q :demos:demo-world:core:test`, `gradlew -q :demos:demo-world:android:assembleRelease`,
  `gradlew check --continue`; `gradlew worldRooms -Pblender=...` to regenerate the rooms.

## Risks/open questions
1. **Copy instead of extract** (open question 1): proposed copy now, extraction when the Phase 4 game shows what is
   generic; the cost is about 300 duplicated lines in two demos.
2. **Ten modules from a Blender script** (open question 2): proposed; scripted scenes are reproducible and run the
   add-on's checks, but they are not hand-authored rooms. The guide chapter (G3-3) will show authoring one room by
   hand in the panel as well.
3. **Fill cost on the phone** may be over budget in the large rooms; the demo can only lower the shadow map size. A
   render scale would be a separate engine task.
4. **Enemies only in the player's room:** keeps the flow field and AI cheap; enemies do not follow through doors
   (doors shut during fights anyway).
5. **Removing the spikes:** with `demo-world` in place, `demos/spike-s3-07` and `spike-s3-08` could be removed; that
   is the developer's call (still open from earlier tasks) and not part of this task.
6. **Phone frame drops to 30 fps (found 2026-12-14, deferred: the developer will check it at the end).** Playing on
   the developer's phone (debug APK), the overlay showed engine 13.5 ms a frame (max 17.3; on this phone `demo-arena`
   measured 18.5 ms and F3-020 11.9 ms), so a frame has about 3 ms to spare before it misses vsync and shows at 30
   fps. Two one-frame spikes push frames over:
   - sector generation, 7.0 ms average and 8.9 ms worst on the phone (0.4 ms on desktop), done in one frame when a
     new sector is needed;
   - room builds: the streamer always loads at least one room a frame, whatever its 4 ms budget, and one room
     takes 3-8 ms on the phone (emulator: 2.5 ms average, 5.1 ms worst, `room.yard` heaviest); worst streaming frame
     23 ms.
   A debuggable APK runs Java noticeably slower; the release APK has no overlay, so it is not measured yet. Options
   when this is picked up: (a) spread a room's build over several frames and drop the "at least one room a frame"
   rule in `WorldStreamer` (kit change, no ADR); (b) also generate sectors on a background thread (the generator does
   no GL work, but `CODING_GUIDELINES.md` allows only documented asset-loading threads, so it needs an ADR); and first
   measure a non-debuggable build to separate debug overhead from the real cost.
   A 15-room phone walk added a third spike: a save took up to 29.5 ms (saves happen on a cleared fight, a key, the
   pause and every 60 s); moving the JSON write off the frame, or writing smaller, belongs with the same check.

## Implementation notes (2026-12-14, I3-470)
- **Delivered:** `demos/demo-world` (`core`, `desktop`, `android`) with `WorldDemo` (config, dev `Options`: `--seed`,
  `--walk`, `--fresh`, `--continue`, `--map`), `TitleScene` (Continue with the slot's seed and rooms visited, New
  world, Quit), `WorldScene` (procgen, streaming, rooms, fights, keys, hearts, deaths and respawn, corner and full map,
  pause, autosave, the walk and its measurements), `WorldSave` (slot 0), `WorldWalk`, `TimedRoomBuilder`, and the
  copied `EnemyStates`, `ActorAnimation`; ten rooms from `assets-src/blender/world_rooms.py` (exported by the add-on,
  all "ok"); prefabs, `world/rules.json`, `input.json` (action `map`, a touch Map button) and the manifest (47
  assets). Gradle tasks `worldSchema` and `worldRooms` (opt-in, `-Pblender`).
- **Tests:** `WorldDemoTest` (6), `WorldGoldenTest` (1; seed 7: (0, 0) `1dd4a16df641ac75`, (1, 0)
  `1b7648d756e59d0d`, (0, 1) `4823aa5047116b9d`), `WorldSessionTest` (2; headless with a stub GL, the real rules and
  rooms), `ArchitectureTest` (6).
- **Measured** (seed 7, the walk: `--walk N` on desktop, intent extras `walk`/`seed` on Android debug builds; the
  result is shown wrapped in the caption and kept in the saves' global data under `demo.walk`):

  | | Desktop (dev run) | Emulator API 23 (debug APK) | Phone (debug APK) |
  |---|---|---|---|
  | Rooms walked | 15 (and 50) | 15 | 15 |
  | Digest | `1dd4a16df641ac75` | the same | the same |
  | Generation, warm avg / worst | 0.21 / 0.85 ms | 0.14 / 0.27 ms | **3.03 / 5.74 ms** (cold 7.11) |
  | Streaming, worst frame | 1.39 ms | 2.8 ms | **10.2 ms** |
  | Room build, avg / worst | 0.30 / 0.5 ms | 0.5 / 1.7 ms (yard) | 3.3 / 7.4 ms (yard) |
  | Worst frame while streaming | 5.8 ms, 0 over 33.4 | 31 ms, 0 over | **63 ms, 2 over** |
  | Render calls, most | 133 | 133 | 162 |
  | Save | 1,465 B (15 rooms); 2,911 B (50) | 1,465 B | 1,465 B, worst 29.5 ms |

  Playing on the phone: engine 13.5–16.7 ms a frame, 45–60 fps; render calls 78–128.
- **Acceptance criteria:** 1 met (golden test; the same digest on the three devices). 2 met (`WorldSessionTest`;
  on the phone, a 15-room walk, the app stopped, Continue showed "Seed 7, 16 rooms visited" and the world came back
  with its map, `F3-043-phone-resumed.png`). 3 **partly**: save after 50 rooms 2.9 KB (< 4 KB) and render calls under
  250 are met; generation on the phone is 3–6 ms (target 2 ms) and frames go over budget there (risk 6, deferred by
  the developer). 4 met. 5 met (screenshots below). 6: see the completion report.
- **Screenshots:** `F3-043-desktop-title.png`, `F3-043-desktop-fight.png`, `F3-043-desktop-resumed-map.png`,
  `F3-043-emulator-walk.png`, `F3-043-phone-title.png`, `F3-043-phone-map.png`, `F3-043-phone-resumed.png`,
  `F3-043-phone-walk.png`.
- **Deviations:**
  - No `modules.json`: `RoomModules` reads the modules from the room glTFs, so the list would only repeat them.
  - No typed seed on the title (the skin has no text field style): `--seed` on desktop, the `seed` extra on Android.
  - Enemies do not use a per-fight flow field: `World.addSystem` takes one system per class and has no
    `removeSystem`, and `NavGrid` has a fixed origin, so one `SwarmSystem` runs with a placeholder grid and the
    enemies' `Swarm.directDistance` is 40 m (they steer straight at the player inside a fight room). A movable or
    per-room grid would be an engine/kit task.
  - Generation is timed by regenerating a sector when `SectorGenerated` arrives (the streamer reports no time).
  - The walk moves the player in a straight line at 9 m/s through walls (no `Mover`), kills a fight's enemies 2 s
    after arriving and breaks barrels; numbers from room 10 on are reported apart from the first rooms (code and
    shaders warming up).
  - The walk options are read only in debuggable Android builds.
  - Enemy and pickup shaders are warmed up at start (spawned out of sight, `materials().warmUp`, destroyed).
  - A cleared fight or a taken key asks for a save at the end of the frame (at most one a frame), not at once.
  - The full map has a **Close map** button: on a phone the map covered the Map and pause buttons and took their
    taps, so it could not be closed (found by the developer; fixed and checked on the phone).
  - Screenshots are next to this spec (the repository's convention), not in `documents/screenshots/`.
- **Findings:** the engine keeps saves in memory unless `EngineConfig.saveFolder` is set (`WorldDemoTest` checks the
  demo sets it); `tools/dev-scripts/run-desktop.sh` stops the window with `Stop-Process`, so the save on close does
  not run there; `run-emulator.bat demo-world` works (a crash report seen once came from a second emulator start on
  port 5554 while one was booting); on the first phone walk the full map was open in the screenshot, not reproduced
  since (probably a touch on the Map button).
