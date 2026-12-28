# Roadmap

> Status: approved (the developer, 2026-11-30). Phases 1–4 lead to a
> vertical slice of the first game, an original top-down roguelike shooter with a cartoon look and a persistent,
> procedurally generated world (ADR3-009). The other genres from `VISION.md` follow from Phase 5. Each phase ships a
> playable demo built on the previous ones.
>
> **Order after Phase 5b** (set by the developer, 2026-12-20): navmeshes and their demo (Phase 6), the editor with its
> tile, dungeon and terrain builders (Phase 7, formerly Phase 11), the low-poly FPS on Phase 6's navmeshes (7b), the 3D
> RPG (7c); Phases 8, 9 and 10 come after that. Earlier records that say "Phase 11" for the editor mean Phase 7, and
> "Phase 7" for the RPG means Phase 7c.

## Guide chapter at every phase gate
As in Ember2D, every phase exit gate requires a **user guide chapter** in `documents/guide/`:
- written from the delivered code and demos;
- reviewed and approved by the developer.

A phase is not complete until its chapter is approved.

## Phase 0 — Foundation (port)
Bring Ember2D's runtime over and make it 3D-ready, without rendering features yet:
- 3D `Transform` and hierarchy;
- pointer rays;
- the data layer and composition root;
- launchers and dev tools;
- tools, and the common gameplay features (`kit.common`).

Spike S3-01 (gdx-gltf and cartoon shading on the emulator) may run alongside, once the developer approves the
gdx-gltf download.

**Exit gate:**
- An empty 3D scene (a clear colour and a camera) runs on desktop and on the API 23 emulator.
- Every carried-over test passes, and the architecture rules and module check run.
- Guide chapter `00-getting-started.md` is approved.

## Phase 1 — Rendering with the cartoon look
> Changed 2026-12-04 (ADR3-011, approved by the developer): the shader system comes first in this phase, and the
> exit gate adds `demo-shaders`.

- **The shader system (ADR3-011):**
  - shader and material assets, the GLSL chunk library, variants, hot reload;
  - the built-in shading models `PBR`, `TOON`, `UNLIT` and `EMISSIVE`;
  - the frame graph and post effects: glow, pixelation, screen-space edges, colour grading;
  - effects: water, dissolve, hit flash, scrolling UV, rim, and outline normals for hard edges.
- **Models and scenes:** glTF assets through the manifest, and entities with a `Model` component.
- **Cartoon shading and outlines** (ADR3-010); directional and point lights; one shadow map; fog.
- **Decals** (bullet holes, scorch marks) and **instancing** for many identical objects (projectiles).
- **Cameras:** the top-down rig (follow, look-ahead, shake), plus orbit for viewing.
- **Tools:** picking with rays; 3D debug drawing; render panels in the dev tools.
- **Level loading** from glTF nodes (ADR3-006).

**Exit gate:**
- `demo-viewer` loads a glTF room with the cartoon look, outlines, a shadow, decals and the top-down camera.
- `demo-shaders` (ADR3-011) shows each built-in shading model, effect and post effect, and one custom
  shader written in the demo, on desktop and Android.
- Desktop and emulator budgets are met (low-poly tier).
- Guide chapter `01-rendering-and-cameras.md`.

## Phase 2 — Shooter core
- **Planar collision** (`ember.collision`, ADR3-005): walls, movement with sliding, triggers, casts, projectiles.
- **Grid navigation and flow fields** (`ember.navgrid`, ADR3-008).
- **Features in `kit-gameplay`:** `character` (top-down twin-stick movement, dodge), `combat` (weapons, projectiles
  and fire patterns, hits, damage, knockback), `ai` (perception, simple state machines, swarm movement).
- **Skeletal animation playback** with cross-fades (run, shoot, hit, die), through gdx-gltf.
- **3D particles,** hit flashes, screen shake, and **positional sound.**
- **Controls:** keyboard and mouse, gamepad, two touch sticks.
- **The first game's design spec** `GD3-001` is written and approved at the start of this phase.

**Exit gate:**
- `demo-arena`: one hand-made arena, the player against waves of enemies, on desktop and Android.
- Budgets from spike S3-07 met on the emulator.
- Guide chapter `02-collision-combat-and-ai.md`.

## Phase 3 — Procedural, persistent world
- **Room modules** from Blender with sockets (ADR3-006), and the **Blender add-on** (ADR3-003, amendment 1).
- **The seeded generator** (`kit.procgen`): room graphs, sectors generated on approach, locked doors, special rooms.
- **Persistence:** world seed, generator version and room changes in the save; migrations; golden layout tests.
- **Minimap** and room reveal; doors and transitions.

**Exit gate:**
- A world generated from a seed, explored across several sessions, with cleared rooms and destroyed props kept.
- Generation time and save size within the budgets of spike S3-08.
- Guide chapter `03-procedural-worlds.md` (including the Blender add-on and room authoring rules).

## Phase 4 — The first game: vertical slice
- **Run structure** and progress that carries over (from `GD3-001`), in the game's own module (`games/`).
- **Features as needed:** `stats` (upgrades and modifiers), `inventory` (loot, pickups), `interaction`.
- **A boss,** menus, settings, saves, audio mix, touch layout, phone budgets.

**Exit gate:**
- The first game's vertical slice (scope fixed in `GD3-001`) plays from start to a boss on desktop and Android.
- Guide chapter `04-making-a-game.md`.

## Phase 4b — The map and prefab editor (approved by the developer, 2026-12-15, ADR3-013)
**Complete:** accepted by the developer 2026-12-16.

The first part of the editor, moved ahead of Phase 5 at the developer's request. It runs inside a game's desktop dev
build.
- **Edit mode:** a free camera, move, rotate and scale handles, snapping, undo.
- **Prefab editor:** create, preview, change components, save.
- **Map files** (JSON, ADR3-013) and the **map editor:** place, duplicate, delete, save, play.
- **Rooms:** room size, door sockets and the room checks, so a map works with the world generator.

**Exit gate:**
- A room is built from prefabs in the editor, saved, and played in a generated sector on desktop and Android.
- Guide chapter `04b-map-and-prefab-editor.md`.

## Phase 5 — Physics and platformers
- **`ember-physics`** (Jolt through xJolt, ADR3-005; Android minSdk 29): bodies, triggers, ray and shape
  casts, joints; the `kit-physics` bridge.
- **`kit.character`:** a kinematic capsule controller (slopes, steps, moving platforms) and camera collision.
- **Animation:** blending layers, state machines, root motion, events.
- **Platformer features** (coyote time, buffering, wall jumps, ledges) as character abilities any game can use.
- **Environment** (the developer's request of 2026-12-16): sky, ambient light from the sky, low-lying fog,
  softer shadows, weather and ambient particles, set per level in a file.

**Exit gate:**
- `demo-platformer25d` (side view) and `demo-platformer3d`, on desktop and Android.
- Guide chapter `05-physics-and-platformers.md`.

## Phase 5b — The physics shooter (proposed)
Asked for by the developer 2026-12-16; design draft `specs/GD3-002-PHYSICS-SHOOTER.md`. A second top-down shooter, a
full game in a generated world with uneven ground, strewn with props and items: destructible props, explosions,
ragdoll enemies, jumping and platforms. Android minSdk 29.
- **Generated ground** for `kit.procgen`: heights from the seed, themes, scattered props and items, checks.
- **Shooter features on physics** in `kit-physics`: movement, projectiles, hits, triggers, senses.
- **Path finding over ramps and drops,** one floor at a time; full navmeshes stay in Phase 6.
- **The game** in `games/`, with hand-made places from the map editor set into the ground.

**Exit gate:**
- The first version, its size fixed in `GD3-002`, plays from start to its boss on desktop and Android.
- A guide chapter (`05b`).

## Phase 6 — Navmeshes
- **`ember-nav`** (ADR3-008, spike S3-04 first) and the `kit-nav` bridge: navmeshes, path queries and crowds.
- **Both kinds of navigation stay** (set by the developer, 2026-12-20): the grid navigation and flow fields
  (`ember.navgrid`, `kit.ai`'s paths over heights) are kept unchanged; `ember-nav` adds navmeshes beside them, and a
  game picks either or both. Nothing in the grid path is replaced or reworked in this phase.

**Exit gate:**
- `demo-navmesh`: agents and crowds on a navmesh over floors, ramps and drops, on desktop and Android.
- The grid navigation's tests and demos pass unchanged.
- Guide chapter `06-navmeshes.md`.

## Phase 7 — The editor (formerly Phase 11)
A professional, integrated 3D editor with the ease of Unity or Godot, built right after the navmeshes, before the remaining genres, so that
their worlds are made in it. It grows from Phase 4b's map and prefab editor and the dev tools (ADR3-003 amendment 1,
ADR3-013); it is a program of the engine that opens games and demos (`EDITOR_REQUIREMENTS.md` and
ADR3-014, approved 2026-12-22).
- **The editor's core:** scene view and gizmos, hierarchy, inspector, prefab editing, asset browser, undo, play mode.
- **3D tile builder:** modular tiles and auto-tiling.
- **Dungeon builder:** room-based and procedural dungeons (on `kit.procgen`), edited by hand afterwards.
- **Terrain builder:** sculpting (mountains among them), texture painting, prefab painting, grass and tree painting,
  water placement.
- **Particle system:** effects of several emitters, forces, collision, trails and beams, with an editor.
- **Environment and post effects** made in the editor and kept in files; **viewports:** several views in the editor,
  split screen and cameras drawing into textures in games.
- **Shader graph:** surface shaders and post effects from nodes, written as ordinary shader assets.

**Exit gate:**
- A level of each kind (tiles, a dungeon, a terrain) built in the editor and played from it.
- Guide chapter `07-editor.md`.

## Phase 7b — Low-poly FPS
- **The first-person controller and view model;** hitscan weapons; cover and squads in `kit.ai` (on Phase 6's
  navmeshes, which are not built again here).

**Exit gate:**
- `demo-fps` (low-poly) on desktop and Android.
- Guide chapter `07b-first-person.md`.

## Phase 7c — 3D RPG
- **Features:** `quests`, `dialogue` (Ink, with camera framing), `equipment`, NPC schedules.

**Exit gate:**
- `demo-rpg3d`: a village, a dungeon, a conversation, a quest.
- Guide chapter `07c-rpg.md`.

## Phase 8 — Racing (after the editor)
- **`kit.vehicle`** (on `kit-physics`): raycast wheels, tuning data, tracks, checkpoints and laps, AI drivers, chase
  and cockpit cameras.

**Exit gate:**
- `demo-racing`: two tracks, AI opponents, touch steering.
- Guide chapter `08-racing.md`.

## Phase 9 — Simulation and strategy
- **`kit.selection`** and strategy features: an RTS camera, selection and orders, formations, fog of war, resources,
  building placement.
- **Scale:** GPU instancing, LOD and culling for hundreds of units; time controls.

**Exit gate:**
- `demo-strategy` (a skirmish against AI) and `demo-sim` (a small colony or city builder).
- Guide chapter `09-strategy-and-simulation.md`.

## Phase 10 — Semirealistic (desktop)
- **The high-quality desktop pipeline:** IBL from HDR environments, cascaded shadows, SSAO, bloom, tone mapping,
  colour grading, anti-aliasing, LOD and occlusion, the clustered or deferred lighting decision (S3-06),
  fog that catches the light and a night sky (F3-166).
- **The third-person shooter's cover and aiming, and weapon models in the FPS.**

**Exit gate:**
- `demo-tps` and `demo-fps-hd` on desktop, at 60 fps on the reference PC.
- Guide chapter `10-semirealistic.md`.

## Phase 11 — Open ends, playing together, large lands (approved by the developer 2026-12-28)
- **A. Open ends:** tests without chance, streaming without dropped frames, ways round in streamed rooms, fewer
  animation steps far away, navmesh links that are found.
- **B. Playing together:** up to four people on one device, with a shared or a split screen.
- **C. Large lands:** terrain loaded piece by piece, made in the editor. Starts with spike S3-15.

**Exit gate:**
- `demo-coop` and `demo-wilds` on the desktop and Android.
- Guide chapter `11-together-and-far.md`.

## Later candidates
Online co-op, Vulkan.
