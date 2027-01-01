# F3-091 — The physics shooter: game module and first areas

- Status: Implemented 2026-12-20 (I3-950); the phone's rounds are in F3-094 (2026-12-25), and
  the hash of seed 7 is `632f9f4032f14ccc` there too (2027-01-01).
  Approved by the developer 2026-12-18 with the rest of Phase 5b's specs (F3-076 to F3-094), every proposal as
  written, the setting and the name included
- Phase: 5b
- Module / package: `games/<name>` (`core`, `desktop`, `android`), package `dev.ember3d.games.<name>`
- Depends on: GD3-002; F3-044 (Ember Shooter's game module, as the model); F3-078 to F3-090; F3-042 (minimap); F3-083
- Tasks: I3-950

## Goal
Start the physics shooter as a real game: its module, setting and name, **one sector of about 12 areas with 3 themes**
streamed around the player, the player with jumps on uneven ground, the camera, the minimap, and the places made by
hand. Enemies, the boss (F3-092), weapons, items, menus and saving (F3-093) follow on this base.

## Scope
- **Setting and name (proposed, the developer decides in this review):**
  - **Setting:** an overgrown valley of old quarries and ruins, taken over by scrap machines; the player is a
    salvager clearing it area by area. It fits the three themes (forest, quarry, ruins), the props (crates, barrels,
    carts, rubble) and enemies that can be thrown about.
  - **Name:** *Tumble Valley* (things tumble; the valley is the world). Alternatives: *Rubble Run*, *Scrap Hollow*.
  - Module `games/tumble-valley`, package `dev.ember3d.games.tumble`, application id `dev.ember3d.games.tumble`.
- **Module layout** (the developer's rule for readable, maintainable game code: packages by feature, one job a class):
  - `dev.ember3d.games.tumble` — `TumbleGame` (configuration), `TumbleComponents` (the registry);
  - `.world` — sector setup (`ValleyWorld`: rule, themes, streamer, ground, cover, water), area roles;
  - `.player` — the player's prefab wiring, `PlayerAimSystem` on `HeightAim` (F3-084), falls;
  - `.camera` — the top-down camera rig with look-ahead towards the aim (F3-075's note: the view ahead is short);
  - `.enemy`, `.boss` — F3-092; `.weapon`, `.item` — F3-093; `.ui` — HUD, minimap, menus; `.save` — F3-093;
  - `.scene` — `TitleScene`, `ValleyScene` (playing), `PauseOverlay`.
  - `core/assets/`: `themes/`, `scatter/`, `cover/`, `places/` (maps), `prefabs/`, `models/`, `sounds/`, `music/`,
    `areas.json`, `input.json`, `manifest.json`.
- **The sector:** one sector of 4 × 4 plan cells with about 12 areas; 3 themes (forest at the start, quarry in the
  middle, ruins near the boss); hand-made places: the start (a safe place), two jump passages, a ruin with ramps, the
  boss's arena (F3-090). A path of gates from the start to the boss with side areas for items.
- **Streaming:** `WorldStreamer` with `GroundBuilder` (F3-078), areas drawn around the player by graphics level (3 on
  `LOW`, 5 on `MEDIUM`, F3-083); a loading screen only at the start.
- **The player:** capsule character, top-down movement with jumps (F3-065), `HeightAim`, the four helpers the
  developer keeps from F3-075 (proposed: shadow, ledge colours, landing marker; the camera following the ground), falls
  costing health (F3-084).
- **The camera:** top-down at about 55°, distance by device (closer on phones), look-ahead of up to 3 m towards the aim,
  the see-through window on trees and tall props (F3-081).
- **The minimap** (F3-042) shows areas, gates and the player, with heights as shading.
- **Input:** keyboard and mouse, gamepad, touch (twin sticks, a jump button above the aim stick, F3-075's layout).

## Non-goals
- Enemies, boss, weapons beyond one blaster, items, menus beyond a title and pause, saving: F3-092, F3-093.
- More than one sector.

## User-facing behaviour
From the title, the player starts in the safe place, walks and jumps through generated areas of three themes joined by
paths, with hand-made places among them, and reaches the boss's arena (empty in this task), with a minimap.

## API sketch
A game, so no public API; its structure:
```java
public final class TumbleGame {                       // dev.ember3d.games.tumble
    public static final String NAME = "tumble-valley";
    public static EmberGame.Config config(boolean devMode);
}
public final class ValleyWorld {                       // .world — owns the sector's systems for a scene
    public ValleyWorld(SceneContext context, long seed);
    public void prime(Vector3 at);                      // behind the loading screen
    public void update(Vector3 player);                 // UPDATE
    public Ground ground();
}
public final class ValleyScene extends Scene { }       // .scene
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** n/a (game code); classes follow the coding guidelines, one responsibility each, no class over about
  400 lines.
- **Names:** domain words of the game (valley, area, salvager); engine words where engine things are meant.
- **Units and conventions:** as the engine.
- **Per-frame calls:** no allocation in the playing scene's update (checked by the allocation test as in Ember Shooter).
- **Cost:** as the engine's parts.
- **Internal state:** n/a.
- **Misuse:** n/a.

## Data model
Assets as listed; the world seed chosen at a new game; nothing saved yet (F3-093).

## Dependencies
`ember-core`, `ember-physics`, `kit-gameplay`, `kit-physics`; Android minSdk 29 (ADR3-004, amended). Art from KayKit
and Kenney packs already in the register's licence notes, or made by script; any new pack is asked for first.

## Lifecycle/resource ownership
`ValleyWorld` owns the streamer, builders and pools for a playing scene and releases them when the scene ends.

## Error handling
Data errors at start with the file and field; a generation failure (F3-079's ninth attempt) shows a message and returns
to the title in release, throws in dev mode.

## Performance considerations
Phone at `MEDIUM`: 60 fps median through the sector with no enemies (F3-094 measures the whole game); no step over 2 ms
while streaming.

## Worked example
```json
// areas.json (part)
{ "modules": [ { "id": "area.open", "footprint": [1, 1], "gates": "any", "weight": 4 },
               { "id": "area.long", "footprint": [2, 1], "gates": "ends", "weight": 1 } ],
  "places": [ { "map": "places/start.map.json", "role": "safe" },
              { "map": "places/foreman-arena.map.json", "role": "boss" } ],
  "themes": { "byDepth": [ ["forest", 0, 3], ["quarry", 4, 8], ["ruins", 9, 99] ] } }
```

## Acceptance criteria
1. The game builds and runs on desktop and the phone (release); title → playing → pause → title works.
2. A sector of about 12 areas in 3 themes with the five hand-made places is generated from a seed; the same seed gives
   the same sector on desktop and the phone (hash).
3. The player can walk and jump from the start to the boss's arena without leaving the paths' areas (a scripted run).
4. The minimap shows the areas and gates.
5. 60 fps median on the phone at `MEDIUM` in the scripted run; no streaming step over 2 ms.
6. The game's package layout as above; Architecture and Android-safety tests pass.

## Tests
`ValleyWorldTest` (seed hash, places present, scripted walk headless with physics), `TumbleArchitectureTest`, an
allocation test of the playing scene, the scripted run on the phone for the numbers.

## Risks/open questions
1. **Setting and name** are the developer's; the module and package names follow whatever is chosen.
2. **Art:** tuft, tree and prop models for three themes; first versions by script or from the packs in the register.
3. **Camera distance on phones** may need to be closer than 14 m for readable heights; tuned in play.

## Implementation notes (I3-950, 2026-12-20)
**Decided.** Setting, name and identifiers as proposed: *Tumble Valley*, `games/tumble-valley`, package and
application id `dev.ember3d.games.tumble`; the Android app is named "Tumble Valley" (no "Ember3D" prefix, the
developer's rule of I3-860). The module was made with `gradlew newGame` and its generated `MainScene` replaced.

**Layout** (checked by `TumbleArchitectureTest`): the root (`TumbleGame`, `TumbleComponents`), `world` (`ValleyData`
reads themes, places, theme bands, area modules and rules; `ValleyWorld` owns ground builder, streamer, world state,
edges and visits for a scene; `ValleyEdges`; `AreaVisits`; `ValleyRoute`; `RouteWalker`), `player`
(`ValleyPlayer`, `PlayerAim`, `PlayerAimSystem`, `LandingMarkerSystem`), `camera` (`ValleyCamera`,
`GroundFollowCamera`), `weapon` (`ValleyCombat`: health, shots, the blaster, breaking props, explosions), `ui`
(`ValleyHud`: health, area name, minimap, full map), `scene` (`TitleScene`, `ValleyScene`, `PauseOverlay`,
`WalkPilot`). Only `scene` puts the features together, and `world` uses none of the others. No class is over
310 lines.

**The sector.** Grid 4 × 4 cells of 32 m, 8 to 9 rooms asked of the generator, which with the places' footprints
gives 10 to 14 areas (40 seeds checked). The five places are specials, so every seed has them: `start` (role safe),
`steps-passage` and `block-passage` (the two jump passages), `ramp-ruin` (a leaf) and `foreman-arena` (the deepest
room, 64 × 32 m). Themes by depth from the safe room: forest 0–1, quarry 2, ruins 3 and deeper; the ruin and the arena
are tagged ruins. The spec's worked example had bands 0–3, 4–8, 9+; a sector of about 12 areas is at most 5 to 6 deep,
so those bands left the ruins out.

**Kit additions** (`kit.procgen`, small and general): `ThemeBands` reads `"themes": {"byDepth": [[id, from, to]]}` in
`areas.json`, and `GroundRule` takes bands as a fourth argument (a tag first, then the band, then the hash as before);
a place's header may carry `"theme"`, which tags its module as an area's `theme:` tag does. Tests: `ThemeBandsTest`,
`PlaceRulesTest`.

**Engine fix found here** (`ember-physics`): `PhysicsScene.liftOutOfGround` (F3-076) asked xJolt for each awake body's
motion type every step, and the binding makes a new `EMotionType.values()` array on each call: 38 kB in 60 steps with
20 awake crates over a height field. It now reads the scene's own table of loose bodies; 48 bytes in those 60 steps
(a one-off). `PhysicsStepBudgetTest.awakeBodiesOverAHeightFieldMakeNoGarbage` checks it.

**Single sector.** The generator gives every sector exits on all four sides, and the streamer makes the neighbouring
sectors' areas next to the player as it would in a larger world (the dev line counted 14 to 16 ground areas near the
edges, with 11 in the valley); `ValleyEdges` puts four invisible static walls at the sector's bounds, so they are seen
but not entered.

**Visits.** Ground areas publish no `RoomEntered`; `AreaVisits` does, and marks the area visited in `WorldState`, so
that the minimap (F3-042) fills in as the player goes.

**Dev options** (`DevLauncher`): `--seed <n>`, `--play` (no title), `--walk` (the scripted run, logged by
`WalkPilot`: frames, median, 95th percentile, longest frame and streaming step), `--exit`.

**Measured on desktop** (`--seed 7 --walk --exit`, dev build, this PC): the valley of seed 7 has 11 areas, hash
`632f9f4032f14ccc`; the walk reached the arena through 4 areas in 3014 frames with no jump; frame median 5.56 ms,
95th percentile 5.61 ms (vsync off in the dev window); longest streaming step 1.09 ms (heights). A second run had
one frame of 55.9 ms with no streaming step over 1.11 ms; to be watched on the phone.

**Minimap.** The kit's corner map shows 9 cells across at 120 dp, which leaves the 4 × 4 sector at about 9 px a cell
on a 1280-pixel window; the game shows 5 cells across at 140 dp. A desktop picture mid-walk shows the walked areas,
their gates, the next areas as outlines and the player. In dev builds the debug overlay covers the HUD's health panel
(top left); release builds have no overlay.

**Tooling.** `tools/dev-scripts/capture-window.ps1` now makes itself DPI-aware before reading the window's size: on a
scaled display it cut the picture to the scaled size (1038 × 614 of a 1298 × 767 window).

**Tests.** `ValleyWorldTest`: 40 seeds give 10–14 areas, the five places and three themes, the start in the forest;
the hash of seed 7 is pinned and equals the one computed without building; every place passes `PlaceChecks` on
12 seeds; the scripted walk with physics reaches the arena on seeds 7, 3 and 11, staying in the route's areas; each
jump passage is crossed through its middle with jumps (up to 1.9 m and 2.9 m over its floor).
`ValleyAllocationTest`: 120 frames of streaming, the character and physics make no per-frame garbage.
`TumbleArchitectureTest`: the module rules and the layout above.

**Deviations.**
- The minimap has no shading by height (F3-042's widget draws areas, gates and the player only); it is left to the
  map work of F3-093.
- Of F3-075's helpers the game has the ground shadow, the landing marker and the camera following the ground; ledge
  colours are not given on generated ground, whose edges are slopes, not ledges.
- The jump passages keep a walkable way round the high blocks (`PlaceChecks` refuses gates that cannot be reached
  by steps), so the walk to the arena needs no jump; the passages' own test makes the jumps.
- `ValleyWorld` takes its parts (world, events, assets, prefabs, physics, data, flags, seed, detail) rather than the
  sketch's `SceneContext`, so the tests build it headless; `prime` and `update` take x and z.
- `ramp-ruin` levels its ground (flatten, rim 6) rather than keeping it: on seed 7's slope a kept ground ran under
  its floors (FLOOR_OVER_FLOOR).

**Phone builds.** The Android launcher takes the dev options as extras in debug and profile builds, and the game has
Ember Shooter's profile build type (release code and shrinking, the debug key, the overlay):
`gradlew :games:tumble-valley:android:assembleProfile`, then
`adb shell am start --el seed 7 --ez walk true -n dev.ember3d.games.tumble/.android.AndroidLauncher`. The valley's
line (`valley`: areas and hash) and the walk's line (`walk`) are in logcat.

**Still to do (the developer).** On the phone: the release build's title → playing → pause → title (criterion 1);
the hash of seed 7 in the profile build's log against `632f9f4032f14ccc` (criterion 2); the walk's numbers at
`MEDIUM` (criterion 5). Pictures of the three themes and the minimap (criterion 4) with them.

