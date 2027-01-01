# Implementation Plan

> Status: approved (the developer, 2026-11-30). One task at a time, in
> this order. Each task needs a spec at template depth and an approved plan before code (`SPEC_DRIVEN_WORKFLOW.md`).
> Each phase's tasks get outline specs when the phase starts; each is expanded to full depth when its task starts
> (`SPEC_DRIVEN_WORKFLOW.md`, "Spec status").

## Spikes
| ID | Question | Time box | When |
|---|---|---|---|
| S3-01 | Which gdx-gltf version works with libGDX 1.14.x? Can its shader provider host the cartoon shading and inverted-hull outlines of ADR3-010, with shadows and skinning? What do they cost for a low-poly scene (50 outlined models, 4 lights, one shadow map) on desktop and the API 23 emulator (OpenGL ES 3.0)? Does it survive an Android context loss? | 3 days | run 2026-12-03/04, on the developer's phone 2026-12-04; finding in `spikes/S3-01-GDX-GLTF-TOON.md`, accepted by the developer 2026-12-04; the developer asked for a shader system instead of further spiking (ADR3-011) |
| S3-07 | The first game's combat budget on the emulator: 300 projectiles (instanced), 60 enemies with flow-field movement on a 64×64 grid, 100 decals, planar collision at a 60 Hz fixed step | 2 days | start of Phase 2 |
| S3-08 | Generation and persistence: time to generate and load a sector of 20 rooms on the emulator; save size after 50 explored rooms; layout determinism across desktop and Android | 1 day | start of Phase 3 |
| S3-02 | Do a physics library's natives work on desktop and Android (debug and R8 release)? What do a capsule character and 200 bodies cost? (first gdx-bullet, then Jolt through xJolt) | 2 days | run 2026-12-16 with xJolt: good from API 29, does not load on API 23; `spikes/S3-02-PHYSICS.md`, accepted by the developer 2026-12-16 (ADR3-005, ADR3-004 amended) |
| S3-03 | With gdx-gltf: blending two animations and a layer, root motion, and animation events. Cost for 30 skinned characters on the emulator? | 1 day | run 2026-12-16 on desktop and the phone (emulator left out by the developer's choice): yes, with our own pose blender; `spikes/S3-03-ANIMATION.md`, finding proposed |
| S3-09 | Ragdolls with xJolt: can they drive our skinned glTF models, and what do 6 cost on the phone beside 150 bodies? | 1 day | start of Phase 5b (GD3-002); planned 2026-12-18 (`spikes/S3-09-RAGDOLLS.md`) |
| S3-10 | Generated ground: time to make an area (heights, mesh, physics collision, 100 props) while playing on the phone; same heights on every device; do props at rest on slopes fall asleep? | 1 day | start of Phase 5b (GD3-002); planned 2026-12-18 (`spikes/S3-10-GENERATED-GROUND.md`) |
| S3-04 | recast4j: licence, Android build, navmesh build time for a 100×100 m level, path and crowd costs | 1 day | run 2026-12-21 on desktop and the API 23 and 24 emulators (`spikes/S3-04-RECAST4J.md`); phone rounds 2026-12-25: tile and crowd times miss their limits |
| S3-05 | Instancing, LOD and culling for 500 units in libGDX 3D; what is left on the emulator? | 2 days | run 2026-12-23 on desktop and the phone instead of the emulator: yes; finding accepted by the developer (`spikes/S3-05-UNITS.md`) |
| S3-06 | The semirealistic desktop pipeline: gdx-gltf forward versus clustered forward or deferred, SSAO and cascaded shadows on GL 3.3 at 2560 x 1440 | 3 days | start of Phase 10; planned 2026-12-23 (`spikes/S3-06-SEMIREALISTIC-PIPELINE.md`) |

## Phase 0 — Foundation (port)
- **I3-000 Repository** — done 2026-11-29:
  - Ember2D's engine-generic packages copied and renamed to `dev.ember3d`;
  - the build (Gradle wrapper, version catalog, module check, ArchUnit fixtures);
  - 294 carried-over tests passing (`TRANSFER.md`);
  - the planning documents.
- **I3-010 3D Transform** (F3-001) — done 2026-11-30:
  - `Transform` with a `Vector3` position, a `Quaternion` rotation and a `Vector3` scale;
  - interpolation between fixed steps (as Ember2D's);
  - optional parent and child links, with world matrices computed once per frame;
  - the carried-over `World` adapted (it pre-registers `Transform` and stores previous transforms).
- **I3-020 Pointer rays** (F3-002) — done 2026-11-30: replace the 2D `ScreenToWorld` with a pointer-to-`Ray` provider. The input API
  gains `pointerRay(pointer, out)`, and touch controls are unchanged. A helper intersects the ray with a horizontal
  plane, for top-down aiming.
- **I3-030 Data layer** (F3-003) — done 2026-12-03: port `ember.data`.
  - The component registry, prefabs (JSON, versions, migrations), hot reload, R8 keep rules.
  - Field kinds `Vector3` and `Quaternion` (Euler angles in JSON).
  - The registry can list components and fields as data (for the Blender add-on in Phase 3).
  - The 2D field kinds and the Tiled spawner stay out.
- **I3-040 Composition root** (F3-004) — done 2026-12-03: port `ember.app`.
  - `EmberGame`, `EngineContext`, `EngineConfig` (with the quality tier), scenes and transitions, the settings
    store.
  - Rendering goes through a `Renderer` interface that Phase 1 fills; Phase 0 clears the screen.
- **I3-050 Launchers** (F3-005) — done 2026-12-03: port `ember-desktop` (LWJGL3, GL 3.3 core profile available) and `ember-android`
  (OpenGL ES 3.0, lifecycle, context loss, R8 rules); crash logs, dev logs.
- **I3-060 Dev tools** (F3-006) — done 2026-12-03: port `ember-devtools`: the ImGui panels (entities, inspector, time, frame, events,
  assets) and hot reload. 3D panels and in-game editing come with their phases (ADR3-003, amendment 1).
- **I3-070 Tools** (F3-007) — done 2026-12-03:
  - port `tools/android-api-check` (the Android API lint);
  - port `tools/asset-tools` (manifest generation, with glTF and HDR types recognised; added in Phase 1).
- **I3-080 kit-gameplay** (F3-008) — done 2026-12-03: create the `kit-gameplay` module (ADR3-007) and port Ember2D's health, damage,
  pools, spawners and `HitFlash`-like feedback into `kit.common`. Hit and hurt boxes are redone on planar colliders
  in Phase 2. The Ink `DialogueRunner` moves to Phase 7 (`kit.dialogue`).
- **I3-090 Empty 3D scene** (F3-009) — done 2026-12-03: a camera and a clear colour on desktop and the emulator. This is the Phase 0
  exit check.
- **I3-095 Project generator** (F3-007, `new-game` part) — done 2026-12-03, new games go to `games/<name>`: port `tools/new-game` with the `blank` template, whose
  launchers come from the F3-009 demo. Genre templates (ADR3-007) arrive with the games and demos. Moved here from
  I3-070 (developer, 2026-12-03), because the template needs the first demo.
- **G3-0 Guide chapter** `00-getting-started.md` — approved by the developer 2026-12-03. With it the Phase 0 exit gate is met.

## Phase 1 — Rendering (approved by the developer, 2026-12-04)
Specs F3-010 onwards are written just in time. The order puts the shader system (ADR3-011) first, because every
later rendering task draws through it.
- **I3-100 gdx-gltf and models** (F3-010) — done 2026-12-04: gdx-gltf 2.3.0 in the register (S3-01); glTF model
  assets through the manifest, one `GLTFLoader` per file; a `Model` component and its render system; the GLSL version
  per platform; `demo-shaders` started.
- **I3-110 Shader system core** (F3-011) — done 2026-12-04 (desktop and phone): shader assets, the GLSL
  chunk library (gdx-gltf's shaders vendored and split), `#include`, variants and their cache, built-in uniforms,
  compile errors and the error shader, hot reload, context loss.
- **I3-120 Materials and shading models** (F3-011, one spec with I3-110) — done 2026-12-04 (desktop and phone;
  toon has bands, not a ramp texture): material assets and glTF `extras`, parameters, render state,
  per-entity overrides; `PBR`, `TOON` (ramp, highlight, rim, stepped shadow), `UNLIT`, `EMISSIVE`.
- **I3-130 Lights, shadow map and fog** (F3-013) — done 2026-12-04 (desktop and phone): directional, point and
  spot lights with a light budget per object, one shadow map with bias settings, fog.
- **I3-140 Frame graph and post effects** (F3-014) — done 2026-12-04 (desktop and phone): named
  passes, render targets on demand, the post effect chain; glow (bloom), pixelation, colour grading, vignette and
  fade.
- **I3-150 Outlines** (F3-015) — done 2026-12-04 (desktop and phone): inverted hulls with averaged
  outline normals; screen-space edges from depth and normals as a post effect; phone budgets for both.
- **I3-160 Effects library** (F3-016) — done 2026-12-04 (desktop and phone): water (scrolling normals, depth fade,
  foam), dissolve, hit flash, scrolling UV, rim and hologram.
- **I3-170 demo-shaders** (F3-017) — done 2026-12-04 (desktop, API 23 emulator, phone): each shading model, effect and post effect, and one custom shader written in
  the demo; measured on desktop, the API 23 emulator and the developer's phone.
- **I3-180 Decals and instancing** (F3-018) — done 2026-12-04 (desktop, API 23 emulator and phone): `renderer.decals()` with pooled quads in one draw per texture, `Model.instanced` with one instanced draw
  per model part.
- **I3-190 Cameras** (F3-019) — done 2026-12-06 (desktop, API 23 emulator, phone): the top-down rig (follow, dead
  zone, look-ahead, bounds, pixel snap), orbit (drag, wheel, pinch, auto-rotate) and shake, in `ember.camera`.
- **I3-200 Picking, 3D debug drawing and render panels** (F3-020) — done 2026-12-06 (desktop, API 23 emulator,
  phone): `renderer.picking()`, 3D shapes in the debug overlay, Ctrl + click selection and the Camera, Lighting and
  Shaders panels in the dev tools.
- **I3-210 Level loading from glTF nodes** (F3-021, `ember.scene3d`, ADR3-006) — done 2026-12-06 (desktop, phone):
  `LevelLoader` turns glTF nodes into entities by custom properties (meshes, prefabs, spawn points, lights) and
  `Model.node` draws one node of a model; `demo-empty` loads a test room.
- **I3-220 demo-viewer** (F3-022): the Phase 1 exit demo — done 2026-12-06 (desktop, API 23 emulator, phone): a
  glTF room loaded with `LevelLoader`, the toon look with outlines, the sun's shadow, scorch decals on click or tap,
  and the top-down camera following a pawn; budgets measured (emulator 0.8 ms over its recorded target).
- **I3-225 Windows launch scripts** (F3-034) — done 2026-12-06: root `.bat` scripts launch desktop, the API 23
  emulator and an adb-connected phone for `demo-empty`, `demo-shaders` and `demo-viewer`; usage is in the root
  `README.md`. Device launches remain unverified in this session.
- **G3-1 Guide chapter** `01-rendering-and-cameras.md`, with a section on writing shaders — written 2026-12-06,
  approved by the developer 2026-12-14. With it the Phase 1 exit gate is met.

## Phase 2 — Shooter core (started 2026-12-06 under the developer's standing approval of 2026-12-04)
Listed after spike S3-07 (`spikes/S3-07-COMBAT-BUDGET.md`, run 2026-12-06): the simulation is cheap; draw calls set
the budget (at most 250 render calls in the arena on the phone). Engine and kit features stay genre-free (ADR3-009);
the first game's own rules wait for its module in Phase 4. Art: the developer's KayKit "Prototype Bits" pack (CC0,
`assests/`), copied into each demo that uses it.
- **S3-07 Combat budget** — run 2026-12-06 (desktop, API 23 emulator, phone): logic about 0.15 ms per fixed step on
  the emulator; 8-part characters cost 24 draws each; skinning cap raised from 12 to 48 bones.
- **GD3-001 The first game's design spec** (`specs/GD3-001-FIRST-GAME.md`): the core loop, controls, camera, combat
  feel and the vertical-slice scope; the developer answered its four questions 2026-12-14 (after a death the player
  returns to a safe room and cleared rooms stay cleared; working title Ember Shooter; a fixed camera that may rotate;
  the dodge is a dash).
- **I3-300 Planar collision** (F3-023, `ember.collision`, ADR3-005) — done 2026-12-06: circles, boxes, rotated boxes and convex
  polygons on XZ with height ranges; a uniform grid; layers and masks; triggers with enter and exit events;
  kinematic movement with sliding; ray, circle and point queries; debug drawing.
- **I3-305 Model part merging** (F3-024, from S3-07) — done 2026-12-06: parts of a model that share a material and a skin become one
  mesh at load time.
- **I3-310 Grid navigation** (F3-025, `ember.navgrid`, ADR3-008) — done 2026-12-06: walk grids built from collision, A\* paths and flow
  fields shared per goal.
- **I3-320 Skeletal animation playback** (F3-026) — done 2026-12-06: an `Animator` component (play, cross-fade, speed, loop, clip end
  events) through gdx-gltf; the 48-bone cap; warm-up of skinned variants.
- **I3-330 Twin-stick controls** (F3-027) — done 2026-12-06: keyboard and mouse (aim on the ground plane), gamepad,
  two touch sticks; `ember.input.TwinStick`, with aim snapping for sticks.
- **I3-340 `kit.character`** (F3-028) — done 2026-12-06: top-down twin-stick movement and dodge on planar collision;
  `CharacterMotor`, `TwinStickControl`, knockback from `Damaged`.
- **I3-350 `kit.combat`** (F3-029) — done 2026-12-06: weapons, pooled instanced projectiles, fire patterns, hit and
  hurt shapes, damage, knockback, impact decals; `kit.common`'s health and hit flash on planar colliders.
- **I3-360 `kit.ai`** (F3-030) — done 2026-12-06: perception (sight on the plane), small state machines, swarm
  movement on flow fields; `kit.common.Intent` drives motors and weapons.
- **I3-370 3D particles** (F3-031) — done 2026-12-06: pooled particle effects and emitters drawn as camera-facing
  quads in one draw call per texture and blend, for hits, muzzle flashes and deaths.
- **I3-380 Positional sound** (F3-032) — done 2026-12-06: sounds placed in the world, heard from the camera's
  listener; loops that follow entities, emitters, weapon sounds.
- **I3-390 demo-arena** (F3-033) — done 2026-12-06: the Phase 2 exit demo; one hand-made arena, the player against
  waves of enemies, on desktop and Android; budgets from S3-07.
- **G3-2 Guide chapter** `02-collision-combat-and-ai.md` — written 2026-12-06, approved by the developer
  2026-12-14. With it the Phase 2 exit gate is met.

## Phase 3 — Procedural, persistent world (started 2026-12-14 on the developer's go-ahead)
Listed after spike S3-08 (`spikes/S3-08-GENERATION-PERSISTENCE.md`, run 2026-12-14). Generating is cheap and the same
on every device; loading is the cost (57 ms a sector on the phone), and with no view culling a loaded sector is 534
render calls. GD3-001's decisions (2026-12-14) apply: after a death the player returns to a safe room, cleared rooms
stay cleared and new sectors open. Approved by the developer 2026-12-14; each task still gets its spec first.
**At a glance** (2026-12-14; each spec's status line is the detail):

| Task | Spec | Status | Needs |
|---|---|---|---|
| I3-400 Room modules | F3-035 | Done | — |
| I3-405 View culling | F3-036 | Done | — |
| I3-410 Blender add-on | F3-037 | Done | I3-400 |
| I3-420 Seeded generator | F3-038 | Done | I3-400 |
| I3-430 Sector streaming | F3-039 | Done | I3-405, I3-420 |
| I3-440 World persistence | F3-040 | Done | I3-420, I3-430 |
| I3-450 Rooms, doors, transitions | F3-041 | Done | I3-430, I3-440 |
| I3-460 Minimap | F3-042 | Done | I3-420, I3-440 |
| I3-470 demo-world | F3-043 | Done | all above |
| G3-3 Guide chapter 03 | — | Approved 2026-12-15 | I3-470 |

- **S3-08 Generation and persistence** — run 2026-12-14 (desktop, API 23 emulator, phone): the same layout digest on
  all three; a 20-room sector generates in 0.02–0.9 ms and loads in 7–9 ms on the emulator and 57 ms on the phone; a
  save after 50 explored rooms is 1.3 KB.
- **I3-400 Room modules** (F3-035, `ember.scene3d`, ADR3-006) — done 2026-12-14: a room module describes itself in its glTF (a `room`
  node with the footprint and role, `socket` nodes with side, width and tag); `RoomModules` reads them once per asset;
  room authoring rules (cell size, pivots, export settings).
- **I3-405 View culling** (F3-036, `ember.render`, from S3-08) — done 2026-12-14: models outside the camera's view are skipped in the
  world pass and the shadow pass, from model bounds; render calls of a sector on the phone back under S3-07's 250.
- **I3-410 Blender add-on** (F3-037, `tools/blender-addon`, ADR3-003 amendment 1): an "Ember" panel to mark prefabs,
  colliders, triggers, spawn points, sockets and the room node, and edit component fields from the component schema;
  checks and one-click glTF export; tested against sample scenes in `assets-src/`.
- **I3-420 Seeded generator** (F3-038, `kit.procgen`): room graphs on a sector grid from rules in JSON (room count,
  module weights, special rooms, locked doors); one `RandomXS128` per sector from the world seed, the sector and the
  generator version; golden layout tests.
- **I3-430 Sector streaming** (F3-039, `kit.procgen`, `ember.scene3d`): sectors generated when approached and loaded
  over several frames within a per-frame budget; sectors joined through matching exits; far sectors unloaded; doors,
  caps and exits placed at sockets.
- **I3-440 World persistence** (F3-040, `ember.save`, `kit.procgen`): the world seed, generator version and generated
  sectors in the save; one world flag per changed room (doors, props, loot, cleared); changes applied when a room
  loads; migrations for generator versions.
- **I3-450 Rooms, doors and transitions** (F3-041, `kit.interaction` or `kit.procgen`): doors close when a room's
  fight starts and open when it is cleared, locked doors and keys, the safe room the player returns to after a death,
  transitions between rooms and sectors.
- **I3-460 Minimap and room reveal** (F3-042, `ember.ui`, `kit.procgen`): rooms appear on the map as they are seen;
  cleared, locked and special rooms marked; works on touch.
- **I3-470 demo-world** (F3-043): the Phase 3 exit demo; a world generated from a seed, explored across several
  sessions, with cleared rooms and destroyed props kept, within S3-08's budgets on desktop and Android.
- **G3-3 Guide chapter** `03-procedural-worlds.md`, including the Blender add-on and room authoring rules — written
  2026-12-14, approved by the developer 2026-12-15. With it the Phase 3 exit gate is met.

## Phase 4 — The first game: vertical slice (approved by the developer, 2026-12-14)
No spike: Phases 2 and 3 measured the combat and world budgets (S3-07, S3-08, `demo-arena`, `demo-world`). The game
is **Ember Shooter** in `games/ember-shooter` (GD3-001 decision 2), made with `gradlew newGame` and built from
`demo-world`. Its own rules (runs, weapons, upgrades, the boss) live in the game module; what any game could use goes
in the kits (`kit.stats`, `kit.inventory`, `kit.interaction`, ARCHITECTURE.md). Each task gets its spec first.
**At a glance** (2026-12-15; each spec's status line is the detail):

| Task | Spec | Status | Needs |
|---|---|---|---|
| I3-500 Slice scope | GD3-001 | Done | — |
| I3-505 Default app icon | F3-054 | Done | — |
| I3-510 The game module | F3-044 | Done | I3-500, I3-505 |
| I3-520 Stats and modifiers | F3-045 | Done | — |
| I3-530 Inventory and loot | F3-046 | Done | — |
| I3-540 Interaction | F3-047 | Done | — |
| I3-550 Weapons and upgrades | F3-048 | Done | I3-510, I3-520, I3-530 |
| I3-560 The boss | F3-049 | Done | I3-510 |
| I3-570 Run structure | F3-050 | Done | I3-550, I3-560 |
| I3-580 Menus, settings and sound mix | F3-051 | Done | I3-510 |
| I3-590 Phone budgets | F3-052 | Done | I3-570 |
| I3-600 The vertical slice | F3-053 | Done (a full run by hand is the developer's) | all above |
| G3-4 Guide chapter 04 | — | Approved 2026-12-15 | I3-600 |

- **I3-500 Slice scope** (GD3-001): settle the proposals GD3-001 left open — the run (start, death, the end of a
  sector, what carries over), the 4 weapons, about 8 upgrades and how they are offered, enemy variants, the boss's
  phases and patterns, the rooms of the slice's sector — and set its status to Approved. A design task; no code.
- **I3-505 Default app icon** (F3-054, the developer's request of 2026-12-15): the Ember3D logo as the Android
  launcher icon and the desktop window icon of every demo and game, generated at build time from one image; a game
  replaces it with its own `icon.png`; `newGame` includes it.
- **I3-510 The game module** (F3-044): `games/ember-shooter` from `newGame`, desktop and Android; `demo-world`'s
  scene, rooms, prefabs and rules moved into it as the starting point (the demo stays as the Phase 3 demo).
- **I3-520 Stats and modifiers** (F3-045, `kit.stats`): attributes with base values and modifiers (add, multiply,
  override; timed or permanent), read by the other kits (move speed, fire rate, damage, health); saved with the run.
- **I3-530 Inventory and loot** (F3-046, `kit.inventory`): items and stacks, pickups, loot tables (weights, rolls,
  from a seed), containers; saved.
- **I3-540 Interaction** (F3-047, `kit.interaction`): interactables with a prompt (E, X, or a touch context button),
  range and facing; used for upgrade choices, chests and switches.
- **I3-550 Weapons and upgrades** (F3-048, the game): GD3-001's 4 weapons and the upgrades as modifiers; the upgrade
  choice after a cleared room; weapon pickups.
- **I3-560 The boss** (F3-049, the game, `kit.ai` if a part is generic): the boss room, phases, fire patterns, a
  health bar; the sector's end.
- **I3-570 Run structure** (F3-050, the game): start, death and return to the safe room, the sector's end and the
  next sector, what carries over between runs, in the save.
- **I3-580 Menus, settings and sound mix** (F3-051): title, pause, settings (sound volumes, controls with
  `RebindMenu`, the touch layout with `TouchLayoutEditor`, graphics quality), game over and victory; music and the
  sound categories' mix.
- **I3-590 Phone budgets** (F3-052): the frame drops on the phone deferred from `demo-world` (F3-043 risk 6: sector
  generation, room builds and saves in one frame) and whatever the slice adds; measured on a release build; fill cost
  (render scale or shadow map size) if needed. An ADR first if generation moves to a background thread.
- **I3-600 The vertical slice** (F3-053): the slice plays from start to the boss on desktop, the API 23 emulator and
  the phone, within budget; screenshots and measurements recorded.
- **G3-4 Guide chapter** `04-making-a-game.md`: making a game with `newGame` and the kits, from Ember Shooter —
  written and approved by the developer 2026-12-15.

## Phase 4b — The map and prefab editor (approved by the developer, 2026-12-15, ADR3-013)
**Complete:** accepted by the developer 2026-12-16.

The developer asked on 2026-12-15 for a map and prefab editor before more scenes are made. No spike: the dev tools,
the prefab library and level loading it builds on are in use, and the handles come from a library already in the build.
It edits while the game is covered, never in release or Android builds. Each task gets its spec first.
**At a glance** (2026-12-15; each spec's status line is the detail):

| Task | Spec | Status | Needs |
|---|---|---|---|
| I3-610 Editor base | F3-055 | Done 2026-12-15 | ADR3-013 |
| I3-620 Prefab editor | F3-056 | Done 2026-12-15 | I3-610 |
| I3-630 Map files | F3-057 | Done 2026-12-15 | ADR3-013 |
| I3-640 Map editor | F3-058 | Done 2026-12-16 | I3-610, I3-630 |
| I3-650 Rooms in the editor | F3-059 | Done 2026-12-16 | I3-640 |
| G3-4b Guide chapter 04b | — | Done, approved 2026-12-16 | all above |

- **I3-610 Editor base** (F3-055, `ember-devtools`): edit mode in its own world while the game waits; opening a level,
  room or prefab; a free camera; selecting; move, rotate and scale handles with snapping; undo and redo. Nothing is
  saved yet.
- **I3-620 Prefab editor** (F3-056): create a prefab or open one, add and remove components, change fields with undo,
  pick assets from a list, preview with the real model and collider, save to the game's `prefabs/` folder and the
  manifest, and use the new prefab without a restart.
- **I3-630 Map files** (F3-057, `ember.scene3d`): ADR3-013's JSON format, read by `LevelLoader`; the same checks and
  error messages as glTF levels; the asset tool gives `maps/*.map.json` its ID. No editor work, so it can run beside
  I3-620.
- **I3-640 Map editor** (F3-058): new and open map, choose a base, place prefabs, models and spawn points from a list,
  duplicate, delete, several objects at once, overrides per object, save, and play the map from the editor.
- **I3-650 Rooms in the editor** (F3-059, `ember.scene3d`, `kit.procgen`): a room's size, role, weight and tags, door
  sockets that snap to cell edges, F3-035's checks shown as a list, and the generator using map rooms beside glTF ones.
- **G3-4b Guide chapter** `04b-map-and-prefab-editor.md`: making a prefab and a room in the editor and playing them.
  Its approval and the roadmap's exit gate complete the phase.

## Phase 5 — Physics and platformers (approved by the developer 2026-12-16)
Listed after spikes S3-02 (physics) and S3-03 (animation), both run 2026-12-16. Jolt through xJolt takes about 2 ms a
step on the phone with 200 bodies, queries and a character; games that use it need Android 10 (minSdk 29), everything
else stays on 23 (ADR3-005, ADR3-004). Blending, layers, root motion and events need our own pose blender. Physics and
animation do not depend on each other until the demos. Each task gets its spec first.
**At a glance:**

| Task | Spec | Status | Needs |
|---|---|---|---|
| I3-700 Physics base | F3-060 | Done 2026-12-16 | ADR3-005 |
| I3-710 Queries, triggers and contacts | F3-061 | Done 2026-12-16 | I3-700 |
| I3-720 Physics in levels and maps | F3-062 | Done 2026-12-16 | I3-700 |
| I3-730 Joints and moving platforms | F3-063 | Done 2026-12-16 | I3-700 |
| I3-740 The capsule character | F3-064 | Done 2026-12-17 | I3-710, I3-730 |
| I3-750 Platformer abilities | F3-065 | Done 2026-12-17 (feel: the developer's judgement) | I3-740 |
| I3-760 Follow and side-view cameras | F3-066 | Done 2026-12-17 | I3-710 |
| I3-770 Pose blender | F3-067 | Done 2026-12-17 | S3-03 |
| I3-780 Layers, root motion and events | F3-068 | Done 2026-12-17 | I3-770 |
| I3-790 Animation state machine | F3-069 | Done 2026-12-17 | I3-780 |
| I3-792 Sky and environment files | F3-072 | Implemented 2026-12-17 | — |
| I3-794 Fog and shadows | F3-073 | Implemented 2026-12-17, softness 1 slightly over its phone budget | I3-792 |
| I3-796 Weather and ambient effects | F3-074 | Implemented 2026-12-17, 600 particles over the phone budget | I3-792 |
| I3-800 demo-platformer25d | F3-070 | Done 2026-12-17; the developer's judgement of the feel is open | I3-720, I3-750, I3-760, I3-790, I3-794, I3-796 |
| I3-810 demo-platformer3d | F3-071 | Done 2026-12-17; the developer's judgement of the feel is open | I3-800 |
| G3-5 Guide chapter 05 | — | Done, approved 2026-12-18; Phase 5 complete | I3-810 |

- **I3-700 Physics base** (F3-060, new module `ember-physics`): static, moving and kinematic bodies as components with
  box, sphere, capsule, hull and mesh shapes, mass, friction and layers; stepped in `FIXED` without worker threads;
  memory freed with the scene; no xJolt type in the API. A game that uses the module gets minSdk 29 and the R8 rules
  from the build. **Bodies at rest must fall asleep:** in S3-02, 188 of 200 were still awake after 10 s.
- **I3-710 Queries, triggers and contacts** (F3-061, `ember-physics`): rays, shape sweeps and overlaps with layer masks;
  trigger and contact events on the event bus, sent on the game's own thread.
- **I3-720 Physics in levels and maps** (F3-062, `ember-physics`, `ember.scene3d`, `ember-devtools`): collision shapes
  from glTF levels, prefabs and map files, with a level's mesh as ground; shapes shown by the debug drawing; set and
  saved in the map and prefab editor. The flat colliders keep working as they do.
- **I3-730 Joints and moving platforms** (F3-063, `ember-physics`): fixed, hinge, slider and distance joints with
  limits; kinematic platforms that follow a path from the level or map.
- **I3-740 The capsule character** (F3-064, new module `kit-physics`, `kit.character`): walking, slopes, steps, gravity,
  falling and pushing bodies, for any camera. It is carried and turned by platforms, and keeps a platform's speed when
  the platform starts down (S3-02's trap). It can be moved by an animation's root motion, also when turned or stopped
  by a wall, which S3-03 left open.
- **I3-750 Platformer abilities** (F3-065, `kit.character`, `kit-physics`): jumps with coyote time, buffering and
  variable height, double jumps, wall slides and wall jumps, ledge hanging and climbing. Each is a component that can be
  used alone. Ember2D's kit is the model for the feel.
- **I3-760 Follow and side-view cameras** (F3-066, `ember.camera`, `kit-physics`): a third-person follow rig and a
  side-view rig with look-ahead and limits; camera collision through a probe interface, so `ember.camera` does not need
  `ember-physics`.
- **I3-770 Pose blender** (F3-067, `ember.animation`): S3-03's blender behind today's `Animator`, whose API stays;
  clips stored once per model and shared by its characters (S3-03: 0.17 ms and 33 KB a character instead of about 2 ms
  and 141 KB); blending by weight with the steps in time. Ember Shooter and the demos must look as before, except for
  bones that libGDX distorts by up to 4 cm.
- **I3-780 Layers, root motion and events** (F3-068, `ember.animation`): a second clip on part of the body by bone mask,
  root motion as movement per step, and events at marked times that fire exactly once.
- **I3-790 Animation state machine** (F3-069, `ember.animation`): states, blends by a parameter such as speed, and
  transitions, in a JSON file with hot reload; the character's speed, ground contact and jumps drive it.
- **I3-792 Sky and environment files** (F3-072, `ember.render`, `ember.assets`, `ember.scene3d`; the developer's request
  of 2026-12-16): a sky drawn behind the world (colour gradient with a sun disc, or a picture); ambient light that takes
  its colour from the sky above and the ground below instead of one flat colour; sky, sun, ambient light, fog and colour
  grading together in one JSON file with hot reload, named by a level or map, with a smooth change from one to the next
  (day to dusk, outside to cave). The sky was set aside in F3-013 and had no task since.
- **I3-794 Fog and shadows** (F3-073, `ember.render`): fog that lies in low places and fog that fades into the sky's
  colour; softer shadow edges as a setting; a round shadow straight below a character, which shows where a jump lands.
- **I3-796 Weather and ambient effects** (F3-074, `ember.particles`, `ember.render`): dust, leaves, rain, snow and
  fireflies in a box that follows the camera; wind; flickering lights for torches and fires; light cones for lamps and
  windows; particle effects as JSON files with hot reload. The number of particles depends on the quality tier.
- **I3-800 demo-platformer25d** (F3-070): a side-view level with moving platforms, wall jumps, ledges, pickups and
  checkpoints; made in the map editor; keyboard, gamepad and touch.
- **I3-810 demo-platformer3d** (F3-071): a third-person level with slopes, platforms, pushable crates and hinged doors,
  and camera collision; the same character and abilities as the first demo.
- **G3-5 Guide chapter** `05-physics-and-platformers.md`, written from the two demos. Its approval completes the phase.

**Order:** as listed. I3-770 to I3-796 can come first or in between, as they touch neither new module. Games that set
none of the new environment settings must look as before.

**Handing over (2026-12-17):** the developer approved F3-065 to F3-074; another coding agent implements them. For that
agent:
- **Order:** I3-750, I3-760, I3-770, I3-780, I3-790, I3-792, I3-794, I3-796, I3-800, I3-810. One task per session.
  I3-770 and I3-792 need none of the tasks before them and can come earlier.
- **The specs are approved with the proposals under "Risks/open questions",** so those are decided. Each ends with "Notes
  for the implementer": where the code is, and what was settled after F3-064. Names there that are not in the code yet
  belong to the task. If the code contradicts a spec, follow `SPEC_DRIVEN_WORKFLOW.md` and ask.
- **Read before I3-750, I3-760 and I3-780:** F3-064's implementation notes. They say how the character differs from its
  sketch.
- **Physics library:** what it returns is overwritten by the next call; what is made with `new` is disposed; everything
  runs on one thread; listeners are one per process, never freed. No type of it leaves `ember-physics`.
- **A step allocates nothing.** New systems get a test as `CharacterAllocationTest`; new native memory one as
  `CapsuleTest`'s loop over many scenes.
- **Checks for a task:** `./gradlew -q build` from the root, failures read from the XML reports; the demo on the desktop;
  the phone in release for budgets, with `tools/dev-scripts/`. Budgets on the phone are measured three times and all
  three are written down. If the phone is locked or missing, say so and leave the criterion open; do not enter a PIN.
- **At the end of a task:** implementation notes in the spec, its status, the tables here and in `specs/README.md`,
  `TEST_PLAN.md`, the status in `README.md`, then the report of `CLAUDE.md`. Commit when the developer approves, without
  any attribution line; do not push. Ask before any download or before deleting a spike.

**Budgets:** 60 FPS on the phone in both demos, release build; physics and animation timed in the running demo, since
the phone slows its processor in small test scenes (S3-03).

**Left out, with a proposed place:** reflections and lighting from HDR pictures, shadow cascades, shadows of point and
spot lights, and ambient occlusion (Phase 10, desktop, spike S3-06: too costly for the phone's tier); ragdolls,
destructible props, explosions and the shooter's systems on physics (Phase 5b, GD3-002); vehicles (Phase 8); additive
clips, inverse kinematics and clips from another model's file (when a game needs them; F3-026 had put both kinds of
clips in Phase 5).

**Decided with the approval (the developer, 2026-12-16):**
1. The scope stands as listed, with what is left out, and I3-700 comes first.
2. **Android 10 to 12, still open.** The phone runs Android 13, and the library was never tried on API 29 to 32,
   which physics games promise to support. Proposal: the phone for every task, and one run on an API 29 emulator at the end of I3-700 and at
   the phase gate. The emulator image is a download and waits for the developer's yes.

## Phase 5b — The physics shooter (GD3-002 approved by the developer 2026-12-18)
A second top-down shooter on uneven generated ground, with props that tumble and break, explosions, ragdoll enemies,
jumping and platforms (`specs/GD3-002-PHYSICS-SHOOTER.md`). The first version: one sector of about 12 areas with 3
themes and a boss, 3 enemies, 4 weapons, about 15 kinds of props and 8 kinds of items. Its setting and name are decided
at the start of the game's own task; until then it is "the physics shooter". Android minSdk 29.

**At a glance:**
| Task | Spec | Status | Needs |
|---|---|---|---|
| S3-09 Ragdolls | spike | Run 2026-12-18: yes with our own ragdoll; 3 at once fit the phone, 6 do not (finding accepted 2026-12-18) | — |
| S3-10 Generated ground | spike | Run 2026-12-18: heights the same everywhere, props asleep, slopes walked; collision must be a height field to fit the phone (finding accepted 2026-12-18) | — |
| S3-11 Grass, jungle trees and water | spike | Run 2026-12-18: works and is the same everywhere, see-through window around the player at no cost; the phone misses 60 fps on its screen's resolution and making grass must be cheaper (finding accepted 2026-12-18) | S3-10 |
| I3-820 Prototype: aiming and jumping from above | F3-075 | Implemented 2026-12-18; fixed 2026-12-18 after the developer played it (shots up and down in sight, the pit a lower floor); mode 3 and the helpers approved with F3-084 and F3-091 | — |
| I3-830 Height-field and cylinder shapes | F3-076 | Implemented 2026-12-18; on the phone one make in each first ten takes about 3 ms (budget 1.5, accepted by the developer 2026-12-18), the rest 0.7 to 1.5 | — |
| I3-835 Render fixes: grey textures, blend while playing | F3-077 | Implemented 2026-12-18 | — |
| I3-840 Generated ground | F3-078 | Implemented 2026-12-18; steps over 2 ms on the phone accepted | I3-830 |
| I3-850 Scattering and the checks | F3-079 | Implemented 2026-12-18; one 2.2 ms check step on the phone accepted | I3-840 |
| I3-860 Ground cover: grass and trees | F3-080 | Implemented 2026-12-19; the phone's rounds are in F3-094 (2026-12-25), making grass was not measured by itself | I3-840, I3-835 |
| I3-865 See-through window | F3-081 | Implemented 2026-12-19; on the phone 0.5 to 0.7 ms of GPU time against 0.3, still 60 fps (accepted by the developer 2026-12-19) | I3-835 |
| I3-870 Water areas | F3-082 | Implemented 2026-12-19; 30 bodies in water cost the phone 0.07 ms a step against 0.3 | I3-840 |
| I3-875 Render scale by quality tier | F3-083 | Implemented 2026-12-19; the phone holds 60 fps at Low, Medium and High, and the new ground shader halves the GPU time of a full view | — |
| I3-880 Shooter movement, shots and hits on physics | F3-084 | Implemented 2026-12-19; on the phone 200 shots cost 0.57 to 0.71 ms a step against 0.6 and aiming 0.04 to 0.06 ms against 0.1 | I3-820 |
| I3-890 Senses and swarm movement on physics | F3-085 | Implemented 2026-12-19; 24 enemies cost the phone 0.35 to 0.41 ms a step against 1.5; one-way drops in paths come with I3-900 | I3-880 |
| I3-900 Path finding over heights | F3-086 | Implemented 2026-12-19; a flow field over 96 × 96 m is made in parts, so the longest swarm step fell from 4.3 to about 2 ms on the phone; searches that find no way go over 2 ms | I3-840 |
| I3-910 Breakable props | F3-087 | Implemented 2026-12-19; the phone's rounds are in F3-094 (2026-12-25), 10 breaks in one frame were not measured by themselves | I3-880 |
| I3-920 Explosions | F3-088 | Implemented 2026-12-19; the phone run and the ragdolls of criterion 3 (I3-930) are still to come | I3-910 |
| I3-930 Ragdolls | F3-089 | Implemented 2026-12-19; the phone's rounds are in F3-094 (2026-12-25) | — |
| I3-940 Hand-made places on generated ground | F3-090 | Implemented 2026-12-20; the phone's hash of seed 7 is the desktop's (2027-01-01) | I3-850 |
| I3-950 The physics shooter: game module and first areas | F3-091 | Implemented 2026-12-20 as Tumble Valley; the phone's rounds are in F3-094 (2026-12-25), the phone's hash of seed 7 is the desktop's (2027-01-01) | I3-850 to I3-940 |
| I3-960 The physics shooter: enemies and the boss | F3-092 | Implemented 2026-12-20 (Scuttler, Lobber, Bruiser, the Foreman); the phone's rounds are in F3-094 (2026-12-25) | I3-950 |
| I3-970 The physics shooter: weapons, items, menus and saving | F3-093 | Implemented 2026-12-20 (4 weapons, 15 props, 8 items, upgrades, menus, saving); the phone's rounds are in F3-094 (2026-12-25) | I3-950 |
| I3-980 Phone budgets | F3-094 | Done 2026-12-25: the runs, meter and phone script built 2026-12-20, the desktop misses fixed; phone rounds made 2026-12-21: frame times, worst frame and the `place` step missed; fixed 2026-12-21; phone 2026-12-25: frame times hold by display times, the last two misses fixed and the full rounds made the same day: all held but single area steps of up to 2.21 ms, for which the developer raised the limit from 2 to 2.5 ms | I3-960, I3-970 |
| G3-5b Guide chapter 05b | — | Approved as a task 2026-12-18; `guide/05b-physics-shooter.md` written and approved by the developer 2026-12-20; I3-980's phone rounds are in since 2026-12-25: **Phase 5b is complete** | I3-980 |

The steps of GD3-002: (1) the spikes and a prototype area for aiming and jumping seen from above; (2) ground, themes,
scattering and the checks; (3) the shooter's systems on physics, and path finding with heights; (4) props, breaking,
explosions, ragdolls; (5) the game module with its areas, enemies, weapons, items, boss and menus; (6) phone budgets
and the guide chapter `05b`. The spikes decide how steps 2 and 4 are cut into tasks; each task then gets its spec at
template depth before its code.

**The task list** (written 2026-12-18 from GD3-002's steps and the accepted findings of S3-09, S3-10 and S3-11; approved by
the developer 2026-12-18). Each task gets its spec at template depth, with an API sketch, and the developer's
approval before its code. Every making step that runs while playing must take at most about 2 ms on the phone (S3-10).

Step 1 — try heights from above early:
- **I3-820 Prototype: aiming and jumping from above** (F3-075, `demos/proto-heights`): one hand-made area with ramps,
  ledges and a pit; the capsule character with Phase 5's jumps; aiming with the pointer at what is under it and with a
  stick level from the player's height, with slight snapping to enemies on other heights; shadows, ledge colours and a
  landing marker. Decides GD3-002's risk 2 before the game is built; the developer judges the feel.

Step 2 — the world:
- **I3-830 Height-field and cylinder shapes** (F3-076, `ember-physics`): `RigidBody.Shape.HEIGHT_FIELD` from a grid of
  heights and a cell size, static (S3-10: 0.7 ms on the phone where quarter meshes took 9–19 ms), with an inside, so
  fast parts do not fall through (S3-09); `CYLINDER` for barrels and logs. No xJolt type leaves the module.
- **I3-835 Render fixes** (F3-077, `ember.render`): a grey PNG used as a material's texture is read as grey (S3-11:
  it read as black, with no error); `Material.setBlend` while playing reaches instanced models. Each with a test.
- **I3-840 Generated ground** (F3-078, `kit.procgen`): S3-10's integer heights rule (value noise, terraces, smoothed
  paths and gates, a water level) as a seeded part of the generator, with tests of fixed hashes; an area's mesh coloured
  by height, slope and theme and its height-field collision, made in steps of at most about 2 ms; themes (forest,
  quarry, ruins) as data: roughness, colours, water, props.
- **I3-850 Scattering and the checks** (F3-079, `kit.procgen`): props and items placed by rules from data (how many,
  how far apart, on which slope, near what), set at rest; round props only on flat ground (S3-10); the way between the
  gates kept free. Checks on each area: every gate reached on foot, no prop inside another, items reachable; an area
  that fails is made again with the next number from the seed.
- **I3-860 Ground cover: grass and trees** (F3-080, `ember.render`, `kit.procgen`): grass as an instanced tuft model per
  kind with a small per-instance record (place, size, turn, tint), placed in one pass over the lattice spread over
  frames; wind and fading in an engine grass shader; density and range by quality tier. Trees as instanced models with
  static capsule trunks, made two rows a frame; how trees near the player get a shadow is decided in the spec (S3-11).
- **I3-865 See-through window** (F3-081, `ember.render`): a feature any shader can list: a mask picture, a style
  (smooth, dithered, cut), a radius and a focus point the game sets once a frame; dithered by default. Smooth needs
  blending, which the phone cannot afford for every tree (S3-11: about 20 ms), so the spec decides how only the
  objects inside the window blend, or smooth stays on the desktop tier.
- **I3-870 Water areas** (F3-082, `ember-physics`, `kit-physics`): a component with a level and the depth that stops
  characters; characters wade slower and do not step into deep water; bodies in water get lift and drag inside the
  physics step (Jolt's buoyancy); drawn with `ember.water`.
- **I3-875 Render scale by quality tier** (F3-083, `ember.render`): draw the world at a share of the screen's size and
  scale it up, by tier, and cheaper ground shading; measured first on the phone (S3-11: the bare ground took 18.5 ms at
  full resolution, against 16.7 ms for an empty frame).

Step 3 — the shooter on physics:
- **I3-880 Shooter movement, shots and hits on physics** (F3-084, `kit-physics`): physics versions of the player's
  movement, projectiles (moving points checked by rays), hits and trigger zones, which use `ember.collision` today;
  falling into a pit costs health and returns the player to the last safe ground.
- **I3-890 Senses and swarm movement on physics** (F3-085, `kit-physics`, `kit.ai`): sight by rays over heights,
  hearing, and swarm movement of enemies as capsule characters.
- **I3-900 Path finding over heights** (F3-086, `kit.ai`): each cell of the grid gets a height and links to its
  neighbours by ramp or drop; one floor at a time, a check that no floor lies above another; full navmeshes stay in
  Phase 6.

Step 4 — props, breaking, explosions, ragdolls:
- **I3-910 Breakable props** (F3-087, `kit-physics`): props from prefabs with mass, friction and health; shots and
  walking push them; broken ones are swapped for a few pieces that fade out; a visited area keeps broken props broken.
- **I3-920 Explosions** (F3-088, `kit-physics`): a push for every body in a radius that falls off with distance, cover
  checked by a ray, barrels setting each other off, damage to characters.
- **I3-930 Ragdolls** (F3-089, `ember-physics`): S3-09's ragdoll as a `Ragdoll` component naming parts by bone, with
  sizes and limits from data, made from the model's pose of that frame and given the last hit's push; 3 at once on the
  phone and 6 on desktop by tier, the oldest removed first, each removed when asleep or after 4 s; bones written
  without allocation.

Step 5 — the game:
- **I3-940 Hand-made places on generated ground** (F3-090, `ember-devtools`, `kit.procgen`): the map editor places
  props, ramps and moving platforms in places that are set into the ground (the boss's arena, the safe place, jump
  passages), with the check that no floor lies above another.
- **I3-950 The physics shooter: game module and first areas** (F3-091, `games/`): the setting and name are decided at
  its start; one sector of about 12 areas with 3 themes, streaming, the player, the camera and the minimap.
- **I3-960 The physics shooter: enemies and the boss** (F3-092): 3 enemies and a boss that use the places as weapons
  (pillar 1).
- **I3-970 The physics shooter: weapons, items, menus and saving** (F3-093): 4 weapons, about 15 kinds of props and 8
  kinds of items, menus, saving as GD3-002 says.

Step 6 — budgets and the guide:
- **I3-980 Phone budgets** (F3-094): the whole game measured on the phone in release builds, three times each; limits
  by quality tier written into the specs.
- **G3-5b Guide chapter 05b**, from the delivered code and game, reviewed by the developer: the phase gate.

**No download is needed for either spike:** xJolt 5.3.0.2 has ragdolls, swing-twist joints, skeletons and height
fields.

## Phase 6 — Navmeshes (specs approved by the developer 2026-12-21)
Navigation meshes in the optional module `ember-nav` (recast4j, ADR3-008) and the bridge `kit-nav`, **beside** the grid
navigation: `ember.navgrid`, flow fields and `kit.ai`'s paths over heights are kept unchanged (the developer,
2026-12-20), and a game picks either or both. Phase 5b closes first, once I3-980's phone rounds are in.

**At a glance:**
| Task | Spec | Status | Needs |
|---|---|---|---|
| S3-04 recast4j | spike | Run 2026-12-21 on desktop and the API 23 and 24 emulators: works from API 24, every mesh the same everywhere, crowds make much garbage; the phone rounds are the developer's; finding proposed | — |
| I3-1000 The `ember-nav` module and building navmeshes | F3-095 | Done 2026-12-21; phone numbers with S3-04's rounds and I3-1060 | S3-04 |
| I3-1010 Path queries | F3-096 | Done 2026-12-21; phone numbers and garbage with I3-1060 | I3-1000 |
| I3-1020 Crowds | F3-097 | Done 2026-12-21; phone numbers and garbage with I3-1060 | I3-1010 |
| I3-1030 Changes and streaming | F3-098 | Done 2026-12-21; phone numbers with I3-1060 | I3-1020 |
| I3-1040 Inputs from levels, maps and generated ground; `kit-nav` | F3-099 | Done 2026-12-21; phone numbers with I3-1060 | I3-1030 |
| I3-1050 `kit-nav`: the AI kit on navmeshes | F3-100 | Done 2026-12-21; numbers with I3-1060 | I3-1040 |
| I3-1060 `demo-navmesh` and the phone budgets | F3-101 | Done 2026-12-21; the phone misses the crowd step's budget (accepted by the developer); phone rounds the developer's | I3-1050 |
| G3-6 Guide chapter 06 | — | Approved 2026-12-22 | I3-1060 |
| I3-1070 A cheaper crowd step for phones | F3-174 | Done 2026-12-28, not reviewed; 50 agents 1.9 ms (limit 2), 24 agents 1.1 ms (limit 1, missed); not in the gate | I3-1060 |

**The task list** (written 2026-12-20 from the roadmap; approved by the developer 2026-12-21 with the specs). The specs are
Drafts at template depth with API sketches; after S3-04 each is brought up to date with the spike's numbers and its
choices (version, minSdk, worker thread, tile cache or rebuilds) and approved before its code.

- **S3-04 recast4j** (spike): licence, the Android build (API check at minSdk 23 and 29), building a 100 × 100 m level
  and a 32 m tile, path, crowd and obstacle costs, garbage, saving a mesh, the same mesh everywhere. Needs the
  download of `org.recast4j` `recast`, `detour`, `detour-crowd` (and `detour-tile-cache` with LZ4 for one comparison).
- **I3-1000 The `ember-nav` module and building navmeshes** (F3-095): the module, settings, input (triangles, heights,
  areas, off-mesh links), solo and tiled building, saving as bytes, the nav worker thread (a proposed exception to the
  thread rule), debug drawing; no recast4j type in the API.
- **I3-1010 Path queries** (F3-096): filters with area costs, nearest points, paths with link corners, raycasts along
  the mesh, random points, moving along the surface, sliced searches through a request queue.
- **I3-1020 Crowds** (F3-097): `CrowdAgent` and `CrowdSystem`, moving entities or giving wanted velocities,
  off-mesh links traversed, events, drawing.
- **I3-1030 Changes and streaming** (F3-098): doors by area switches, `MeshObstacle`s rebuilding tiles on the worker,
  tile sources and `NavStreamer`, agents re-planning when tiles change.
- **I3-1040 Inputs** (F3-099): the `nav` and `navLink` level words, `NavLevelInput`, baking with the asset tools, the
  `kit-nav` module and `GroundNavSource` over generated ground.
- **I3-1050 `kit-nav`** (F3-100): `kit.ai`'s `NavBackend`, `Way`, `Walker` and `WalkerSystem` with a grid backend
  (added beside the swarm, nothing changed), and in `kit-nav` the navmesh backend and crowd walkers on characters.
- **I3-1060 `demo-navmesh`** (F3-101): the Tower (baked level), the Crowd, and generated Ground with grid and navmesh
  hunters side by side; scripted budget runs and a phone script; the exit gate's demo.
- **G3-6 Guide chapter `06-navmeshes.md`**, from the delivered code and demo, reviewed by the developer: the phase gate.

## Phase 7 — The editor (requirements approved by the developer 2026-12-22)
A program of the engine that opens games and demos, with tile, dungeon and terrain builders and a shader graph. The requirements are in
`EDITOR_REQUIREMENTS.md` (IDs `ED-` and `EQ-`), the decisions in ADR3-014.

**At a glance:**
| Task | Spec | Requirements | Status | Needs |
|---|---|---|---|---|
| S3-12 Loading a project; the docked workspace | spike | ED-001, 003, 009, EQ-09 | Run 2026-12-22: yes; finding proposed | — |
| S3-13 Tiles and terrain on the phone | spike | section 6's phone limits | Run 2026-12-22: yes, all three | — |
| I3-1100 The editor program and projects | F3-102 | ED-001, 002, 009 to 011 | Implemented 2026-12-22 | S3-12 |
| I3-1105 Workspace | F3-118 | ED-003 to 008 | Implemented 2026-12-22 | I3-1100 |
| I3-1110 Undo, saving and recovery | F3-103 | ED-080 to 085 | Implemented 2026-12-22 | I3-1105 |
| I3-1120 Hierarchy and groups in maps | F3-104 | ED-040, 041, 047 | Implemented 2026-12-22 | I3-1110 |
| I3-1130 Prefabs with children | F3-105 | ED-044 to 046 | Implemented 2026-12-22 | I3-1120 |
| I3-1140 Asset browser and import | F3-106 | ED-060 to 063, 066, 067 | Implemented 2026-12-22 | I3-1105 |
| I3-1150 Scene view, inspector and materials | F3-107 | ED-020 to 029, 042, 043, 064 | Implemented 2026-12-22 | I3-1130, I3-1140 |
| I3-1151 Grouped Open list, the scene first, all menus | F3-125 | ED-012, 013 | Implemented 2026-12-22 | I3-1150 |
| I3-1160 Play mode: the game beside the scene | F3-108 | ED-100 to 104, 106 to 109, 272 | Implemented 2026-12-22 | I3-1151 |
| I3-1162 Play on a phone or emulator | F3-108 | ED-105 | Implemented 2026-12-22 | I3-1160 |
| I3-1165 Exits from map to map | F3-126 | ED-110, 111 | Implemented 2026-12-22 | I3-1160 |
| I3-1152 Several cameras in the renderer; viewports | F3-123 | ED-270, 271, 273 to 275 | Implemented 2026-12-22; ED-275 dropped after a trial | I3-1160 |
| I3-1155 Environment, lights and post effects | F3-124 | ED-250 to 258 | Implemented 2026-12-22 | I3-1150 |
| I3-1170 Tile sets and tile maps in games | F3-109 | ED-120, 125, 126 | Implemented 2026-12-22 | S3-13, I3-1120 |
| I3-1180 Tile builder | F3-110 | ED-120 to 124, 127, 128 | Implemented 2026-12-23 | I3-1150, I3-1170 |
| I3-1190 Dungeon generator | F3-111 | ED-141, 144 to 147 | Implemented 2026-12-23 | I3-1170 |
| I3-1200 Dungeon builder | F3-112 | ED-140 to 145 | Implemented 2026-12-23 | I3-1180, I3-1190 |
| I3-1210 Terrain in games | F3-113 | ED-160, 169, 171 | Implemented 2026-12-23 | S3-13, I3-1120 |
| I3-1220 Sculpting | F3-114 | ED-160 to 163 | Implemented 2026-12-23 | I3-1150, I3-1210 |
| I3-1230 Layers, paths and water | F3-115 | ED-164, 168, 170 | Implemented 2026-12-23 | I3-1220 |
| I3-1240 Grass, trees and painted prefabs | F3-116 | ED-165 to 167 | Implemented 2026-12-23 | I3-1230 |
| I3-1241 Particle system: emitters, curves, forces, collision | F3-120 | ED-220 to 225, 229 to 235 | Implemented 2026-12-23 | — |
| I3-1242 Trails and beams | F3-121 | ED-226 to 228 | Implemented 2026-12-23 | — |
| I3-1243 Particle editor | F3-122 | ED-240 to 244 | Implemented 2026-12-23 | — |
| I3-1245 Shader graph | F3-119 | ED-200 to 206 | Implemented 2026-12-23 | — |
| I3-1250 `demo-editor`, navmeshes in the editor, budgets | F3-117 | ED-180 to 182, EQ-01 to 08 | Implemented 2026-12-23 | I3-1200, I3-1240, I3-1243, I3-1245 |
| G3-7 Guide chapter `07-editor.md` | — | the exit gate | Written 2026-12-23, accepted by default, not yet read by the developer | I3-1250 |
| I3-1255 From the editor to the code | F3-168 | ED-014 to 017 | **Done 2026-12-25** (spec approved the same day); the two buttons still to be judged by the developer; not in the gate | I3-1250 |
| I3-1256 Placing by collision, with snapping | F3-169 | ED-030 to 034 | **Done 2026-12-26** (spec approved the same day); to be tried by the developer; not in the gate | I3-1250 |
| I3-1257 Greybox: shapes in maps and games | F3-170 | ED-295 to 297 | **Done 2026-12-26**, not reviewed by the developer yet; not in the gate | I3-1250 |
| I3-1258 Greybox: drawing and changing shapes | F3-170 | ED-290 to 293, 299 | **Done 2026-12-26**, not reviewed yet; not in the gate | I3-1256, I3-1257 |
| I3-1259 Greybox: editing faces, replacing, glTF | F3-170 | ED-294, 298 | **Done 2026-12-26**, not reviewed yet; not in the gate | I3-1258 |
| I3-1260 The editor's look: themes, letters, icons | F3-171 | ED-300 to 303 | **Done 2026-12-26**, not reviewed yet; not in the gate | I3-1250 |
| I3-1261 Disk space: a panel, and cleaning at the end | F3-172 | ED-304 to 306 | **Done 2026-12-26**, not reviewed yet; not in the gate | I3-1250 |
| I3-1262 Export: Windows program, APK and bundle | F3-173 | ED-307 to 309 | **Done 2026-12-26**, not reviewed yet; not in the gate | I3-1250 |

**In steps:** the core (I3-1100 to I3-1165, in the table's order), tiles (I3-1170, I3-1180), dungeons (I3-1190,
I3-1200), terrain (I3-1210 to I3-1240), particles (I3-1241 to I3-1243), the shader graph (I3-1245), then the demo and the guide. The developer tries each step by hand before the
next begins.

**Working cheaply** (the developer, 2026-12-22):
- All specs (F3-102 to F3-124) were drafted at once at the developer's request, for one review, and approved
  2026-12-22. Before its task each is only brought up to date with what earlier tasks and S3-13 taught.
- **Every task that changes the editor also writes or updates its pages in `guide/editor/`** (the developer's condition
  for the specs, 2026-12-22): how to use what is new, step by step, with a picture. Without its page a task is not done.
- One task per session, started fresh from this table, the requirements it names and its spec.
- S3-13 runs only before step 3, and the pack is turned into glTF only as far as a task needs it.

## Phase 7b — Low-poly FPS (specs written 2026-12-23)
First person: the camera and the hands, shots that hit at once, and enemies that use cover and work together. The specs
F3-127 to F3-131 and this list were written and started under the developer's words of 2026-12-23 ("proceed with
implementation dont wait for approval. take best default for any approvals"); they have not reviewed them yet.

**At a glance:**
| Task | Spec | Status | Needs |
|---|---|---|---|
| I3-1300 First-person camera, look and crouching | F3-127 | Done 2026-12-23 | — |
| I3-1310 View models | F3-128 | Done 2026-12-23 | I3-1300 |
| I3-1320 Hitscan weapons, ammunition, recoil | F3-129 | Done 2026-12-23 | I3-1300 |
| I3-1330 Cover and squads | F3-130 | Done 2026-12-23 | — |
| I3-1340 `demo-fps` and its budgets | F3-131 | Done 2026-12-23, desktop and phone | I3-1310, I3-1320, I3-1330 |
| G3-7b Guide chapter `07b-first-person.md` | — | Written 2026-12-23, not read by the developer; the gate waits for that | I3-1340 |

**Working cheaply:** as in Phase 7; the demo's level is made in the editor's formats and models by script.

## Phase 7c — 3D RPG (specs approved 2026-12-23)
People to talk to, tasks to do, things to wear, and a village with a day of its own. The kits' features do not know each
other (`ARCHITECTURE.md`, rule 7): the game joins them with a line each, and `demo-rpg3d` shows how.

**At a glance:**
| Task | Spec | Status | Needs |
|---|---|---|---|
| I3-1350 Conversations in Ink | F3-132 | Done 2026-12-23, seen on the phone with I3-1400 | — |
| I3-1360 The camera of a conversation | F3-133 | Done 2026-12-23 | I3-1350 |
| I3-1370 Quests | F3-134 | Done 2026-12-23 | — |
| I3-1380 Things in the hand, and equipment | F3-135 | Done 2026-12-23 | — |
| I3-1390 A clock, and people with a day | F3-136 | Done 2026-12-23 | I3-1350 (`Busy`) |
| I3-1400 `demo-rpg3d` and its budgets | F3-137 | Done 2026-12-23, on desktop and phone; all budgets met | all above; `inklecate` |
| G3-7c Guide chapter `07c-rpg.md` | — | Approved 2026-12-23; **the gate is met** | I3-1400 |

**Before I3-1400:** stories of our own need `inklecate` on the writer's computer, a download the developer has to allow
(F3-132, question 1). The other tasks use stories that Ember2D has compiled already.

## Phase 8 — Racing (done 2026-12-23; chapter approved, specs not reviewed yet)
Cars that are prefabs with wheels, tracks that are points in a map, and drivers to race against. `kit.vehicle` knows no
physics; `kit.physics` turns the wheels.

**At a glance:**
| Task | Spec | Status | Needs |
|---|---|---|---|
| I3-1410 Vehicles on ray-cast wheels | F3-138 | Done 2026-12-23 | — |
| I3-1420 Tracks, checkpoints and laps | F3-139 | Done 2026-12-23 | I3-1410 |
| I3-1430 Drivers | F3-140 | Done 2026-12-23 | I3-1420 |
| I3-1440 The camera of a car | F3-141 | Done 2026-12-23 | I3-1410 |
| I3-1450 `demo-racing` and its budgets | F3-142 | Done 2026-12-23, on desktop and phone; all budgets met | all above |
| G3-8 Guide chapter `08-racing.md` | — | Approved 2026-12-23; **the gate is met** | I3-1450 |

## Phase 9 — Simulation and strategy (specs approved 2026-12-23)
Hundreds of units, ordered about on a map, and people who work by themselves. The spike comes first: it decides how many
units the phone can carry. `kit.selection` picks and orders; a new `kit.strategy` carries the orders out (F3-145).

**At a glance:**
| Task | Spec | Status | Needs |
|---|---|---|---|
| S3-05 Hundreds of animated units | spike | Run 2026-12-23: yes, 200 on the phone and 500 on the desktop; finding accepted by the developer (`spikes/S3-05-UNITS.md`) | — |
| I3-1500 Many animated models at once, and detail by distance | F3-143 | Implemented 2026-12-23 | S3-05 |
| I3-1510 The camera of a strategy game | F3-144 | Implemented 2026-12-23 | — |
| I3-1520 Selection and orders | F3-145 | Implemented 2026-12-23 | I3-1510 |
| I3-1530 Groups that walk, and formations | F3-146 | Implemented 2026-12-23 | S3-05, I3-1520 |
| I3-1540 Units that fight, and the fog of war | F3-147 | Implemented 2026-12-23 | I3-1530 |
| I3-1550 Resources, building and production | F3-148 | Implemented 2026-12-23 | I3-1530 |
| I3-1560 Colonists, jobs and time controls | F3-149 | Implemented 2026-12-23 | I3-1550 |
| I3-1570 A computer player | F3-150 | Implemented 2026-12-23 | I3-1540, I3-1550 |
| I3-1580 `demo-strategy` and its budgets | F3-151 | Implemented 2026-12-23 | I3-1500, I3-1570 |
| I3-1590 `demo-sim` and its budgets | F3-152 | Implemented 2026-12-23 | I3-1500, I3-1560 |
| G3-9 Guide chapter `09-strategy-and-simulation.md` | — | Approved 2026-12-23; **the gate is met** | I3-1580, I3-1590 |

## Phase 10 — Semirealistic, on the desktop (specs approved 2026-12-23)
Real materials, light from the surroundings, shadows near and far, and two shooters that use them. The spike comes first:
it chooses how many lights are drawn. Phones and `LOW_POLY` keep what they have; each spec names its fallback.

**At a glance:**
| Task | Spec | Status | Needs |
|---|---|---|---|
| S3-06 The semirealistic pipeline | spike | Run 2026-12-23, finding accepted (`spikes/S3-06-SEMIREALISTIC-PIPELINE.md`) | — |
| I3-1600 Light brighter than white: HDR, exposure and tone mapping | F3-153 | Implemented 2026-12-23 | S3-06 |
| I3-1610 Light and reflections from the surroundings | F3-154 | Implemented 2026-12-24 | I3-1600 |
| I3-1620 Shadows near and far, and shadows of lamps | F3-155 | Implemented 2026-12-24; contact shadows moved to I3-1640 | S3-06 |
| I3-1630 Many lights at once | F3-156 | Implemented 2026-12-24 | S3-06, I3-1600 |
| I3-1635 Fog that catches the light, and a night sky | F3-166 | Implemented 2026-12-24 | I3-1600, I3-1620, I3-1630 |
| I3-1640 Darker corners: ambient occlusion | F3-157 | Implemented 2026-12-24 | I3-1610, I3-1620 |
| I3-1650 Smooth edges, depth of field and motion blur | F3-158 | Implemented 2026-12-24 | I3-1600, I3-1640 |
| I3-1660 Large scenes: simpler models far away, and nothing drawn behind walls | F3-159 | Implemented 2026-12-25 | I3-1640 |
| I3-1670 Materials with textures, and where they come from | F3-160 | Implemented 2026-12-25 | I3-1610 |
| I3-1680 Aiming over the shoulder | F3-161 | Implemented 2026-12-25 | — |
| I3-1690 Taking cover | F3-162 | Implemented 2026-12-25 | I3-1680 |
| I3-1700 Weapons close to the eye | F3-163 | Implemented 2026-12-25 | I3-1610, I3-1680 |
| I3-1710 `demo-tps`: a third-person shooter on the desktop | F3-164 | Implemented 2026-12-25 | I3-1600 to I3-1690 |
| I3-1720 `demo-fps-hd`: the Depot again, semirealistic | F3-165 | Implemented 2026-12-25 | I3-1600 to I3-1670, I3-1700 |
| G3-10 Guide chapter `10-semirealistic.md` | — | Written 2026-12-25; not reviewed by the developer yet; the exit gate | I3-1710, I3-1720 |
| I3-1730 A dark mood on phones: measure first, then build what fits | F3-167 | Done 2026-12-25: all parts, each with a switch, measured on the phone (`demos/spike-s3-14`); not reviewed yet; not in the gate | I3-1635, the phone |

I3-1680 and I3-1690 (aiming and cover) need nothing of the new look and can be done beside it.

## Phase 11 — Open ends, playing together, large lands (approved by the developer 2026-12-28)
All earlier tasks are built. Its specs were written at once at the developer's request
and approved in one review. It takes up the guide chapters' "Known limits" (part A) and the roadmap's "Later candidates" (B and C).
The parts do not need each other, so each can be approved, put off or dropped by itself.

**At a glance:**
| Task | Spec | Part | Status | Needs |
|---|---|---|---|---|
| I3-1800 Tests that do not fail by chance | F3-175 | A | Done 2026-12-29, not reviewed | — |
| I3-1810 Generated worlds without dropped frames | F3-176 | A | Done 2026-12-29, not reviewed | the phone |
| I3-1820 Enemies find their way in streamed rooms | F3-177 | A | Done 2026-12-29, not reviewed | I3-1810 |
| I3-1830 Fewer animation steps far away | F3-178 | A | Ended by its measurement 2026-12-29, not reviewed | the phone |
| I3-1840, I3-1841 Navmeshes: links found; ground reopened and shortcuts | F3-179 | A | I3-1840 implemented 2026-12-29, I3-1841 2027-01-01, not reviewed | I3-1070 |
| I3-1850 Input for several players | F3-180 | B | Implemented 2027-01-01, not reviewed; no real gamepads tried | — |
| I3-1860 Cameras and screens for several players | F3-181 | B | Implemented 2027-01-01, not reviewed | I3-1850 |
| I3-1870 `demo-coop`: the arena for up to four | F3-182 | B | Implemented 2027-01-01, not reviewed; not played by two people yet | I3-1860 |
| S3-15 Can a land of 1 to 2 km be streamed on the phone? | spike | C | Run 2027-01-01: yes, not reviewed (`spikes/S3-15-LARGE-LANDS.md`) | the phone |
| I3-1880 Lands: large terrain loaded piece by piece | F3-183 | C | Implemented 2027-01-01, not reviewed | S3-15 |
| I3-1890 Lands in the editor | F3-184 | C | Implemented 2027-01-01, not reviewed | I3-1880 |
| I3-1900 `demo-wilds`: one kilometre without a loading picture | F3-185 | C | Implemented 2027-01-01, not reviewed; not played by hand yet | I3-1890 |
| G3-11 Guide chapter `11-together-and-far.md` | — | gate | Written 2027-01-01, not read by the developer; the gate waits for that | the parts that are approved |

**Order:** A as listed, then B, then C. I3-1800 comes first, since every later task ends with a full test run. I3-1810 and
I3-1830 begin by measuring; if the phone is within the limits already, they end there.

**Part C changes `VISION.md`,** which does not have large open worlds as a goal; that line is changed only when the part is
approved, and ADR3-016 is written from S3-15's finding.
