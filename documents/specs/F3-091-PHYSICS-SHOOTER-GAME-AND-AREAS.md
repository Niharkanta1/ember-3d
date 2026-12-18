# F3-091 — The physics shooter: game module and first areas

- Status: Draft at template depth 2026-12-18, written with the rest of Phase 5b's specs (F3-076 to F3-094) for one
  review by the developer. **Includes the proposal for the setting and the name** (GD3-002 question 4: decided at the
  start of this task)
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
