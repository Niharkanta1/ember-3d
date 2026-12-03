# Ember3D documents

Ember3D is a 3D game framework in Java on libGDX and gdx-gltf, for desktop and Android, grown from Ember2D's engine
core. It grows around a first game, an original top-down roguelike shooter with a cartoon look and a persistent,
procedurally generated world (ADR3-009), and then aims at:
- 2.5D and 3D platformers;
- low-poly FPS;
- RPGs;
- racing;
- simulation and strategy;
- semirealistic third-person shooters and FPS.

Levels and rooms are authored in Blender with an Ember add-on; an in-game editor comes in a later phase.

These documents are the source of truth. Read them in this order before working on a task:
1. `README.md` (this file)
2. `VISION.md`: what Ember3D is for, the genres, the quality tiers
3. `ARCHITECTURE.md`: modules, packages, dependency rules, the frame, the content pipeline
4. `TECHNICAL_DECISIONS.md` and `adr/`: decisions and the dependency register
5. `ROADMAP.md`: phases, exit gates, guide chapters
6. `IMPLEMENTATION_PLAN.md`: spikes and tasks, in order
7. `SPEC_DRIVEN_WORKFLOW.md`: how a task is done
8. `CODING_GUIDELINES.md`
9. `TEST_PLAN.md`
10. The spec for the current task in `specs/`

Also: `PROJECT_STRUCTURE.md` (where things go) and `TRANSFER.md` (what came from Ember2D and why).

## Status (2026-11-30)
- **The engine-generic part of Ember2D is in** (`ember-core`), with its 294 carried-over tests passing (run 2026-11-29).
- **Accepted by the developer:** ADR3-001 to ADR3-010 (ADR3-003 with amendment 1), the roadmap, the Phase 0 plan,
  the architecture, the API design rules and the test plan (2026-11-29 and 2026-11-30).
- **Not yet approved:** downloading gdx-gltf (for spike S3-01) or any other new library.
- **Done:** I3-010 (3D `Transform`, F3-001) and I3-020 (pointer rays, F3-002), both 2026-11-30; I3-030 (data layer,
  F3-003), I3-040 (composition root, F3-004), I3-050 (launchers, F3-005), I3-060 (dev tools, F3-006), I3-070 (API check and asset tool,
  F3-007), I3-080 (`kit-gameplay` with `kit.common`, F3-008) and I3-090 (empty 3D scene `demo-empty`, F3-009), all
  2026-12-03; 524 tests pass. The empty scene runs on desktop and on the API 23 emulator (started with
  `-gpu host -feature GLESDynamicVersion`, see F3-009).
- **Next task:** I3-095 (`new-game`, the rest of F3-007), then guide chapter G3-0 for the Phase 0 gate.

## Numbering
Ember3D's IDs carry a 3: `ADR3-xxx`, `F3-xxx` (specs), `GD3-xxx` (game design specs), `I3-xxx` (tasks), `S3-xx`
(spikes), `G3-x` (guide gates).
Numbers without the 3 in carried-over code comments refer to Ember2D's documents (`TRANSFER.md`).
