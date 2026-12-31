# Architecture

> Status: approved (the developer, 2026-11-30). The module and package structure below is part of ADR3-007,
> accepted. Packages marked **carried over** exist now (copied from Ember2D); the others
> are planned.

## Layered model
```mermaid
flowchart TD
  GM[games: the first game, later ones] --> KG[kit-gameplay - feature packages]
  DM[demos: viewer / arena / platformers / fps / rpg / racing / strategy / tps] --> KG
  KB[kit-physics - bridge] --> KG
  KB --> PH[ember-physics - optional]
  KN[kit-nav - bridge] --> KG
  KN --> NV[ember-nav - optional]
  KG --> C[ember-core]
  PH --> C
  NV --> C
  DT[ember-devtools - dev only, desktop] --> C
  DT --> KG
  ED[ember-editor - program, desktop] --> DT
  ED --> PH
  ED --> NV
  ED --> DK
  DK[ember-desktop - launcher] --> C
  AN[ember-android - launcher] --> C
  C --> G[libGDX core + gdx-gltf]
  PH --> BU[xJolt]
  NV --> RC[recast4j]
```

## Modules
| Module | Kind | Required | Purpose | Status |
|---|---|---|---|---|
| `ember-core` | Platform | Yes | Engine packages (below). libGDX core and gdx-gltf only; Android-safe | exists (carried-over packages) |
| `ember-desktop` | Platform | Desktop | LWJGL3 launcher (GL 3.3 core profile for the semirealistic tier), packaging | in place (I3-050) |
| `ember-android` | Platform | Android | Android launcher (OpenGL ES 3.0), lifecycle, context loss, R8 rules | in place (I3-050) |
| `ember-devtools` | Optional, dev | No | ImGui panels: entities, inspector, time, frame, assets, render views; grows into the in-game editor | in place (I3-060); Camera, Lighting and Shaders panels and Ctrl + click picking since I3-200 (F3-020); more 3D panels with their phases; the editor since I3-610 (F3-055; only in `ember-editor` since I3-1160), prefabs edited and saved since I3-620 (F3-056), growing in Phase 4b |
| `ember-editor` | Program, dev | No | The editor: opens games and demos of the repository as projects, loads their classes itself, and shows the game and the dev tools in docked panels (ADR3-014) | in place (I3-1100, F3-102): projects, reload, errors; workspace (I3-1105, F3-118): layout, tabs, commands, keys, search, log; assets (I3-1140, F3-106): browser, import, renaming; it uses Phase 4b's editor in `ember-devtools` until I3-1160 |
| `kit-gameplay` | Kit | No | Feature packages (below), usable in any combination | in place (`kit.common`, I3-080; `kit.character`, I3-340; `kit.combat`, I3-350; `kit.ai`, I3-360); more packages per phase |
| `ember-physics` | Optional | No | Rigid bodies, triggers, character and vehicle physics through Jolt (xJolt); no xJolt types in its API; Android minSdk 29, set by the build for every game whose core uses it | rigid bodies in place (I3-700, F3-060), rays, casts, overlaps, zones and hits (I3-710, F3-061), bodies from levels and maps (I3-720, F3-062), joints and movers (I3-730, F3-063), capsules for characters (I3-740, F3-064), water (I3-870, F3-082), ragdolls (I3-930, F3-089); the rest with Phase 5 (ADR3-005) |
| `ember-nav` | Optional | No | Navigation meshes, path queries and crowds through recast4j; no recast4j types in its API; Android minSdk 24, set by the build for every game whose core uses it | building, tiles, saved bytes, the nav worker and drawing in place (I3-1000, F3-095), path queries (I3-1010, F3-096), crowds (I3-1020, F3-097), changes and streaming (I3-1030, F3-098), input from levels and maps, baked files (I3-1040, F3-099), jumps and drops found while building (I3-1840, F3-179) (ADR3-008) |
| `kit-physics` | Bridge | No | `kit.character`, `kit.combat`, `kit.common`'s hits and triggers, `kit.ai`'s sight, and `kit.vehicle` on `ember-physics` | characters (I3-740, F3-064), shots, hits and aiming over heights (I3-880, F3-084), enemies' sight (I3-890, F3-085) breakable props (I3-910, F3-087) and explosions (I3-920, F3-088) , and vehicles (I3-1410, F3-138) in place |
| `kit-nav` | Bridge | No | `kit.procgen`'s ground and `kit.ai` on `ember-nav` | navmeshes on generated ground (I3-1040, F3-099) and `kit.ai`'s walkers, alone and in crowds (I3-1050, F3-100) in place |
| `games/<name>` | Game | — | A real game: core, desktop, android (ADR3-009) | planned (the first game, Phase 2) |
| `demos/<name>` | Demo | — | Small feature demos per phase | `demo-empty` in place (I3-090); the others per phase |

## Packages in `ember-core`
Base package `dev.ember3d`; short form `ember.core` and so on.

| Package | Responsibility | Status |
|---|---|---|
| `ember.core` | Log, time, timers, tweens, state machine, `@PublicApi`, the game loop | carried over |
| `ember.event` | Event bus, scopes | carried over |
| `ember.ecs` | World, entities, families, systems, `EntityRef`, `Transform` | carried over; 3D `Transform` and hierarchy (I3-010, done) |
| `ember.assets` | Manifest, groups, async loading, hot reload | carried over; models, materials and environment types added (Phase 1); `ModelGeometry`, a model's or one node's triangles (I3-700, I3-720); `ModelNode` and files as bytes, type `binary` (I3-1040, F3-099) |
| `ember.input` | Actions, axes, contexts, gamepads, touch controls, rebinding | carried over; pointer rays replace screen-to-world (I3-020, done); `TwinStick` since I3-330 (F3-027); seats for several players (`PlayerInputs`, I3-1850, F3-180) |
| `ember.audio` | Sounds, music, categories; positional sound, loops and emitters (F3-032) | carried over; positional sound in Phase 2; several listeners since I3-1860 (F3-181) |
| `ember.ui` | Scene2D UI, skins, HUD, menus, rebinding UI | carried over |
| `ember.save` | Slots, settings, world flags, migrations | carried over |
| `ember.i18n` | String tables, language switching | carried over |
| `ember.debug` | Debug overlay (F3); 3D debug drawing added in Phase 1 | carried over; 3D lines, boxes, spheres, axes and rays since I3-200 (F3-020) |
| `ember.data` | Component registry, prefabs, Vector3/Quaternion field kinds, keep rules, component schema; level words and drawings that modules add to components (F3-062) | ported (I3-030, done) |
| `ember.app` | Composition root: `EmberGame`, `EngineContext`, `EngineConfig`, scenes, engine settings | ported (I3-040, done); `SplitScreen` since I3-1860 (F3-181) |
| `ember.render` | The shader and material system (ADR3-011): shader assets, GLSL chunks, materials, frame graph, post effects, effects library; models and scenes (gdx-gltf), shading models (PBR and `TOON`, ADR3-010), outlines, lights, shadows, decals, instancing, environment (sky, IBL, fog), LOD, culling, render passes, post-processing | minimal `Renderer` (camera, clear, screen, tier) since I3-040; `Model` and the world pass since I3-100 (F3-010); picking with rays since I3-200 (F3-020); sky and environment files since I3-792 (F3-072), low fog, soft shadows and `GroundShadow` since I3-794 (F3-073); `Flicker` and `LightCone` since I3-796 (F3-074); several cameras (`RenderViews`) since I3-1152 (F3-123); post effects and days in environment files, `EnvironmentArea` since I3-1155 (F3-124); `DetailLevels` and `Model.tint` since I3-1500 (F3-143); `Exposure` and `ToneMap` since I3-1600 (F3-153); the rest planned (Phase 1, 10) |
| `ember.camera` | Camera rigs: top-down, orbit, follow, first person, side view, RTS; shake; collision through a probe interface | top-down, orbit and shake since I3-190 (F3-019); follow, side view, zones and the probe since I3-760 (F3-066); first person since F3-127, strategy since I3-1510 (F3-144), over the shoulder since I3-1680 (F3-161), for a group since I3-1860 (F3-181); things held before the eye with sights and a scope (`ViewModel`, `ViewSight`, F3-128, F3-163) |
| `ember.collision` | Planar collision on the XZ plane: shapes with height ranges, spatial grid, layers, triggers, kinematic movement, casts (ADR3-005) | since I3-300 (F3-023) |
| `ember.navgrid` | Walkability grids with heights and links, A\* paths, flow fields, obstacles (ADR3-008) | since I3-310 (F3-025); heights I3-900 (F3-086) |
| `ember.animation` | Skeletal animation playback and cross-fades (Phase 2); layers, state machines, root motion, events (Phase 5) | playback since I3-320 (F3-026), own blender I3-770 (F3-067), layers, root motion and events I3-780 (F3-068), state machines I3-790 (F3-069), a pose taken over by other code (`PoseOverride`, I3-930, F3-089), clips baked into a picture for crowds (`BakedAnimator`, I3-1500, F3-143), arms and legs that reach a place (`LimbIk`, `Limbs`, I3-1680, F3-161) |
| `ember.scene3d` | Level and room loading: glTF scene nodes to entities by custom properties, prefabs, colliders, sockets | level loading since I3-210 (F3-021), the environment of levels and maps since I3-792 (F3-072); colliders (Phase 2) and room sockets (Phase 3) planned (ADR3-006) |
| `ember.shapes` | Simple solids for levels, by measures or faces: their meshes, what is solid of them, how files have them (F3-170) | since I3-1257 |
| `ember.tiles` | Tile sets and tile maps: the rules that choose pieces, merged chunk models, joined solids, changes while playing (F3-109) | since I3-1170 |
| `ember.terrain` | Landscapes from height files: chunk models, layers, holes, questions to the ground, characters without physics on it (F3-113) | since I3-1210 |
| `ember.land` | Large lands: grids of maps loaded round the player in steps, a coarse far view, questions across pieces (F3-183, ADR3-016) | since I3-1880 |
| `ember.particles` | 3D particles: effects (also as files), bursts, emitters, weather around the camera and wind (F3-074), effects of several emitters with forces, hits and events (F3-120), trails and beams (F3-121); CPU-simulated camera-facing quads drawn by the world pass (F3-031, not libGDX's particle system) | since I3-370 (F3-031) |

## Feature packages in `kit-gameplay`
Base package `dev.ember3d.kit`. A package is added when a phase needs it (ADR3-007).

| Package | Responsibility | May depend on (besides `ember-core`) | Phase |
|---|---|---|---|
| `kit.common` | Health, damage, triggers, pools, spawners, hit feedback, the world's clock (F3-136), going down and being helped up (F3-182); shared events and small component interfaces | — | 0 (port, I3-080) |
| `kit.character` | Character movement modes (top-down, later side view, third and first person) and abilities (dodge, later jumps, wall jumps, ledges); aiming with the upper body and feet on uneven ground (F3-161) | `kit.common` | 2, 5, 10 |
| `kit.combat` | Weapons, projectiles and fire patterns, hits, damage zones, knockback, recoil; shots from the shoulder (F3-161), reloading in steps and parts of weapons (F3-163) | `kit.common` | 2, 10 |
| `kit.ai` | Perception, state machines and behaviour trees, swarm movement, walkers on any `NavBackend` (F3-100), cover and squads (F3-130), people with a day (F3-136) | `kit.common` | 2, 6 |
| `kit.procgen` | Seeded room-graph generation from room modules, sectors, layout rules (ADR3-006); dungeons of tiles (F3-111) | `kit.common` | 3 |
| `kit.stats` | Attributes and modifiers (upgrades, buffs) | `kit.common` | 4 |
| `kit.inventory` | Items, pickups, loot tables, containers | `kit.common` | 4 |
| `kit.interaction` | Interactables, prompts, doors, switches | `kit.common` | 4 |
| `kit.equipment` | Equipping items that change stats | `kit.common`, `kit.inventory`, `kit.stats` | 7 |
| `kit.travel` | Exits from map to map: zones that change the scene (F3-126) | `kit.common` | 7 |
| `kit.quests`, `kit.dialogue` (Ink) | Quests, dialogue with camera framing | `kit.common` | 7 |
| `kit.vehicle` | Cars, tracks, races, drivers and their camera (the wheels turn in `kit-physics`) | `kit.common` | 8 |
| `kit.selection` | Choosing units, orders and queues of orders (F3-145) | `kit.common` | 9 |
| `kit.strategy` | Units in groups and formations, fights by order, fog of war, resources, building, production, colonists and jobs, the computer player (F3-146 to F3-150) | `kit.common`, `kit.selection`, `kit.ai`, `kit.combat` | 9 |
| `kit.cover` | Taking cover as a player: edges along walls and crates, moving along them, leaning out, running on, vaulting (F3-162) | `kit.common`, `kit.ai`, `kit.character`, `kit.combat` | 10 |

## Dependency rules
1. `ember.core` depends on no other engine package.
2. `ember.event`, `ember.ecs`, `ember.assets` and `ember.input` depend only on `ember.core` (and `ember.event`).
3. `ember.render`, `ember.camera`, `ember.animation`, `ember.audio`, `ember.ui`, `ember.particles`, `ember.debug`,
   `ember.i18n`, `ember.collision` and `ember.navgrid` depend only on packages in rules 1–2:
   - `ember.camera` may use `ember.render` for its view and `ember.collision` for its probe;
   - `ember.animation` and `ember.particles` may use `ember.render`;
   - `ember.navgrid` may use `ember.collision` to build grids.
4. `ember.scene3d`, `ember.data`, `ember.tiles`, `ember.shapes`, `ember.terrain`, `ember.land` and `ember.save` may depend on anything in `ember-core`
  except `ember.app`.
5. `ember.app` is the composition root; no engine package depends on it.
6. No engine package names a genre concept.
7. `kit-gameplay` depends only on `ember-core`. Its feature packages depend only on `kit.common` and on the packages
   listed in the table above. No feature package cycles.
8. Optional engine modules (`ember-physics`, `ember-nav`) depend only on `ember-core`. Kit code that needs them goes in
   a bridge module (`kit-physics`, `kit-nav`), as Ember2D's `kit-platformer-box2d`. The kit has an
   interface for it (`CharacterBackend`), which the bridge fulfils and a test can replace.
9. Games and demos may depend on any engine module and kit. Nothing depends on a game or a demo, with two exceptions:
   the cores of demos may use `demos/platformer-common/core`, what both platformer demos share (F3-070), and
   `demos/fps-common/core`, what the shooters share (F3-165).
10. Android-safe Java only in `ember-core`, the kits and game and demo cores; file access only in `ember.assets` and
    `ember.save`; reflection only in `ember.data`.
11. `internal` packages are not public API; public types carry `@PublicApi`.
12. No package or module cycles. Tools may use engine modules where they need the engine's own reading of a file:
    `tools/asset-tools` depends on `ember-core` and `ember-nav` to bake navmeshes (F3-099).
13. `ember-devtools` depends on `ember-core` and on `kit-gameplay`, whose places it shows on sample ground in the map
    editor (F3-090); not on the optional modules, whose data reach it through `GameProject`.
14. Nothing depends on `ember-editor`. It may use every engine module and kit, and games only as classes it loads by the
    name in their `project.json` (F3-102). It uses `tools/asset-tools` for import and the manifest, so that both
    work the same from Gradle (F3-106).

The ArchUnit rules (`ember-core/src/testFixtures/.../EmberArchitectureRules.java`) and the module check in the root
`build.gradle` were carried over and are updated with each new package and module.

## Frame
As in Ember2D, the loop runs the phases `INPUT`, `FIXED` (collision, physics, character movement, gameplay at a
fixed step), `UPDATE`, `LATE` (cameras), `RENDER`. Rendering then does:
1. **Render passes:** shadow maps (one for the sun; on `SEMIREALISTIC` up to four, and those of lamps, F3-155), the ones
   a game adds, and on `SEMIREALISTIC` the surroundings (F3-154): new reflection
   probes, each six views of the world pass, and the sky's cube, a side a frame while the sky changes. Then, for each
   view with lit fog, its cells (F3-166), which all materials and the sky read. Last, for
   each view on that tier, the first pass (F3-157): depth and direction of all solid things, drawn with their own
   vertex stage. Ambient occlusion and contact shadows are worked out from it, and its depths go to the world pass,
   which then works out the colours of each pixel once.
2. **The world pass:** opaque objects (with their outline pass, ADR3-010), then sky, then decals, then transparent
   objects and instanced projectiles. gdx-gltf's shaders render it (PBR or `TOON`), with forward lighting and a light
   budget per object. Models that never move are joined into one mesh per material and cell of 16 m, and on
   `SEMIREALISTIC` on desktops the graphics card leaves out what is behind others (F3-159): what was seen last
   time is drawn first, then the boxes of the rest are tested against it, and the rest is drawn under that condition in
   the same frame. On
   `SEMIREALISTIC` lamps come from lists for the blocks of each view (ADR3-015, F3-156). Transparent materials whose shader reads the scene depth (feature `sceneDepth`, F3-016: water)
   read the depth buffer in place where the GPU allows it, else a copy blitted before their first draw.
3. **Post-processing:** the game's chain of post effects (`renderer.postEffects()`, F3-014): built-in glow,
   pixelation, colour grading, vignette and fade, and the game's own post shaders. While an effect is on, the world
   pass draws into a scene target (colour and depth) made on demand; the last effect writes the window.
   On `SEMIREALISTIC` the scene target holds light brighter than white (F3-153): effects for light come first, then
   exposure and tone map, which always run, then all other effects.
   With 2 or 4 samples a pixel (F3-158, desktops) the world and the first pass are drawn into targets with that many,
   which become one colour and one depth before the first effect.
4. **The UI:** Scene2D, the transition and the debug overlay, on top and never post-processed.

The semirealistic tier may later move to clustered forward or deferred lighting (spike S3-06).

## Content pipeline (ADR3-006)
- **Models, materials, animations, levels and room modules** are glTF 2.0 files, authored in Blender, with the Ember
  add-on from Phase 3 (ADR3-003, amendment 1).
- **Level objects:** nodes carry custom properties (glTF `extras`), for example `prefab`, `collider`, `spawn`,
  `trigger` and `socket`. `ember.scene3d` turns them into entities. `nav` and `navLink` say what they are to a navmesh;
  `bakeNavMeshes` writes `<level>.navmesh` beside a level (F3-099), `bakeLand` the far view of a land (F3-184).
- **Maps** (F3-057) are JSON files, `maps/<name>.map.json`, with objects placed over an optional glTF base; the same
  loader reads them. A map with room and socket properties is a room module for the world generator (F3-059).
- **Generated worlds:** `kit.procgen` assembles room modules from a seed; saves keep the seed, the generator version
  and per-room changes.
- **Prefabs, tuning, input, strings, saves and dialogue** are JSON and Ink, as in Ember2D.
- **The in-game editor** (Phase 4b, ADR3-013) writes the same formats.
