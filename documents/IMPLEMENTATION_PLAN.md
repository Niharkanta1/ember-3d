# Implementation Plan

> Status: approved (the developer, 2026-11-30). One task at a time, in
> this order. Each task needs a spec at template depth and an approved plan before code (`SPEC_DRIVEN_WORKFLOW.md`).
> Specs are written just in time, when their task starts.

## Spikes
| ID | Question | Time box | When |
|---|---|---|---|
| S3-01 | Which gdx-gltf version works with libGDX 1.14.x? Can its shader provider host the cartoon shading and inverted-hull outlines of ADR3-010, with shadows and skinning? What do they cost for a low-poly scene (50 outlined models, 4 lights, one shadow map) on desktop and the API 23 emulator (OpenGL ES 3.0)? Does it survive an Android context loss? | 3 days | alongside Phase 0, after the gdx-gltf download is approved |
| S3-07 | The first game's combat budget on the emulator: 300 projectiles (instanced), 60 enemies with flow-field movement on a 64×64 grid, 100 decals, planar collision at a 60 Hz fixed step | 2 days | start of Phase 2 |
| S3-08 | Generation and persistence: time to generate and load a sector of 20 rooms on the emulator; save size after 50 explored rooms; layout determinism across desktop and Android | 1 day | start of Phase 3 |
| S3-02 | Do gdx-bullet's natives work on desktop and the API 23 emulator (debug and R8 release)? What do a kinematic capsule character and 200 bodies cost? | 2 days | start of Phase 5 |
| S3-03 | With gdx-gltf: blending two animations and a layer, root motion, and animation events. Cost for 30 skinned characters on the emulator? | 1 day | start of Phase 5 |
| S3-04 | recast4j: licence, Android build, navmesh build time for a 100×100 m level, path and crowd costs | 1 day | start of Phase 6 |
| S3-05 | Instancing, LOD and culling for 500 units in libGDX 3D; what is left on the emulator? | 2 days | start of Phase 9 |
| S3-06 | The semirealistic desktop pipeline: gdx-gltf forward versus clustered forward or deferred, SSAO and cascaded shadows on GL 3.3 at 1080p | 3 days | start of Phase 10 |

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
- **I3-095 Project generator** (F3-007, `new-game` part): port `tools/new-game` with the `blank` template, whose
  launchers come from the F3-009 demo. Genre templates (ADR3-007) arrive with the games and demos. Moved here from
  I3-070 (developer, 2026-12-03), because the template needs the first demo.
- **G3-0 Guide chapter** `00-getting-started.md`.

## Phase 1 onwards
Tasks are listed when the phase starts, after its spike, as Ember2D did. The scope of each phase is in `ROADMAP.md`.
The first game's design spec (`GD3-001`) is written at the start of Phase 2 and decides the game-side tasks of
Phases 2–4.
