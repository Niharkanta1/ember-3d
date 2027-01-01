# Vision

## What Ember3D is
Ember3D is a 3D game framework in Java on libGDX, for desktop and Android. It is the 3D sibling of Ember2D:
- **the same engine core:** fixed-step loop, ECS, events, assets by ID, input contexts and rebinding, saves, UI, data
  prefabs and dev tools, carried over from Ember2D (`TRANSFER.md`);
- **3D rendering** through gdx-gltf: a cartoon look with outlines (ADR3-010) and physically based rendering;
- **a shader system for any game shader** (requirement of the developer, 2026-12-04; ADR3-011): shaders and
  materials as assets, a shared GLSL chunk library, post effects, and built-ins such as cartoon, pixelation, water,
  emission and glow. A game can write its own shaders without patching the engine;
- **gameplay features** that any game can combine (`kit-gameplay`, ADR3-007), plus physics and navigation modules;
- **authoring** in Blender with an Ember add-on, and an in-game editor from Phase 4b on (ADR3-003, ADR3-013).

## The first game (ADR3-009)
Ember3D grows around one game first: an **original top-down roguelike shooter** (working title to be chosen).
- **Look:** cartoon shading with outlines, low-poly art.
- **Combat:** twin-stick aiming, heavy enemy fire with readable patterns, bullet holes and damage on walls and props.
- **World:** procedurally generated from a seed and persistent per save; cleared rooms, opened doors, destroyed
  props and taken loot stay that way across runs.
- **Players:** single player.
- **Platforms:** desktop and Android (keyboard and mouse, gamepad, two touch sticks).

Phases 1–4 lead to its vertical slice. Generic parts go into the engine and kits; rules only this game needs stay in
the game until another game needs them.

## Games it must make
| Genre | Typical needs | Quality tier | Phase |
|---|---|---|---|
| 3D top-down shooter (the first game) | twin-stick aiming on a plane, many enemies and projectiles, flow-field AI, procedural persistent world | low-poly | 1–4 |
| 2.5D platformer | 3D art on a side-view plane; the platformer feel of Ember2D's kit | low-poly (desktop and phones) | 5 |
| 3D platformer | third-person character controller, camera collision, moving platforms, animation blending | low-poly | 5 |
| Low-poly FPS | first-person controller, hitscan and projectile weapons, enemy AI on navmeshes, doors and triggers | low-poly | 6 |
| 3D RPG | third-person exploration, dialogue (Ink), inventory, quests, saves, NPC schedules | low-poly, semirealistic on desktop | 7 |
| 3D racing | vehicle physics (raycast wheels), tracks, laps, AI drivers, chase and cockpit cameras | low-poly | 8 |
| 3D simulation and strategy | top-down or RTS camera, selection and orders, hundreds of units (instancing, LOD), economy, building placement | low-poly | 9 |
| Semirealistic third-person shooter | PBR materials, image-based lighting, cascaded shadows, post-processing, cover, aiming, root motion | semirealistic (desktop) | 10 |
| Semirealistic FPS | as above, first person: weapon models, recoil and sway, high frame rates | semirealistic (desktop) | 10 |

Features are not tied to genres: any game may combine them (a platformer with an inventory, an RPG with platformer
moves).

## Quality tiers (ADR3-004)
- **Low-poly:** flat or simply textured models, cartoon or simple PBR shading, a few dynamic lights, one or two
  shadow cascades. It runs on phones (OpenGL ES 3.0) and desktop.
- **Semirealistic:** PBR with image-based lighting, cascaded shadows, SSAO, bloom, tone mapping, anti-aliasing and
  LOD. Desktop only (OpenGL 3.3+). Every feature degrades to the low-poly path or is marked desktop-only.

## Principles (carried over from Ember2D)
- **Code first, data driven:** games are Java; levels, rooms, prefabs, materials and tuning are data, hot-reloaded in
  dev runs.
- **Small public API:** gameplay features in kits, never in the engine. No genre words in `ember-core`.
- **Easy to read, cheap to run:** every API uses familiar 3D vocabulary and a short happy path, and its per-frame
  calls do not allocate (`CODING_GUIDELINES.md`, "API design").
- **A real game leads:** engine features are built when a game needs them, and extracted from games into kits when a
  second game needs them.
- **Spec-driven:** every feature has a spec, an approved plan and tests (`SPEC_DRIVEN_WORKFLOW.md`).
- **Measured:** budgets are set per tier and checked on desktop and the API 23 emulator; real phones by the developer.
- **Every phase ships a playable demo and a guide chapter.**

## Not goals (for now)
- A standalone visual editor before the runtime is proven (ADR3-003). Levels and rooms come from Blender (glTF) and
  data files; the in-game map and prefab editor comes in Phase 4b (ADR3-013),
  the editor program in Phase 7 (ADR3-014).
- Photorealism, ray tracing, Vulkan, consoles and iOS.
- Online networking. Playing together on one device is a goal since 2026-12-28 (Phase 11, part B).
- Endless worlds with streaming terrain. Hand-made lands of up to 2 x 2 km are a goal since 2026-12-28 (Phase 11, part
  C; spike S3-15 said yes on 2027-01-01). The first game's world grows by generated sectors of rooms; the physics
  shooter's (GD3-002) by generated areas of uneven ground joined by paths, loaded one area at a time.
