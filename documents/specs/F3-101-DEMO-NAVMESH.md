# F3-101 — `demo-navmesh`: agents and crowds on navmeshes

- Status: Draft, approved by the developer 2026-12-21 with the rest of Phase 6's specs (F3-095 to F3-101), every
  proposal as written (the nav worker thread included)
- Phase: 6 (the exit demo)
- Module / package: `demos/demo-navmesh` (`core`, `desktop`, `android`; `dev.ember3d.demo.navmesh`)
- Depends on: F3-095 to F3-100
- Tasks: I3-1060

## Goal
The phase's exit demo: **agents and crowds on a navmesh over floors, ramps and drops**, on desktop and Android, with
the grid's navigation shown beside it on the same ground to prove that both stay. It is also where the phase's phone
budgets are measured.

## Scope
Three scenes, chosen from a small title screen (and with `--scene` on desktop):
- **"Tower" (a hand-made level, baked):** about 100 × 100 m: a courtyard, ramps of 15 and 30 degrees, a 40 degree
  slope that is not walked, ledges of 1 and 3 m (a drop link on the 1 m one, none on the 3 m), a two-floor building
  with a stair and a **bridge over a road** (walked on and under), a shallow pool (`water`, cost 3) and a deep one
  (`block`), a ladder link and two doors the player opens and closes. Made in Blender with the Ember add-on's `nav`
  words, baked by `bakeNavMeshes` and read at loading.
  - **Tap or click** on the ground: the picked agent (or all selected, drag to select on desktop) walks there; its way
    and corners are drawn.
  - **Guards:** six with brains (patrol, follow the player when seen, give up) on `Walker`s.
  - **Crates** the player can push (planar collision): they are `MeshObstacle`s and the mesh opens and closes round
    them as they move.
- **"Crowd":** the Tower's courtyard and building with 24, 50 or 64 agents (a button cycles) chasing the player or
  crossing between two gates through the doorway, as `CrowdAgent`s moved by the crowd (`MOVE_ENTITY`, no physics).
  The meter shows the crowd step, the queries and the garbage.
- **"Ground" (generated ground):** `kit.procgen`'s ground from a seed (the demo-ground setup), streamed as the player
  runs, with **two teams of 12 hunters**: red on the grid's flow fields (`SwarmSystem`, unchanged), blue as crowd
  walkers on the streamed navmesh (`GroundNavSource`). Both reach the player; a toggle draws the grid, the mesh or
  both.
- **The player** moves with the twin-stick controls; in "Tower" and "Crowd" it is moved along the mesh
  (`moveAlongSurface`) without physics, in "Ground" as a capsule on planar collision with heights, as demo-ground.
- **Debug view:** the mesh (areas in colours), links, agents' corridors and velocities; the dev tools' panels in the
  dev build.
- **Budget runs** (as Tumble Valley's): `--run tower|crowd|ground`, `--agents N`, `--minutes M`, `--exit`; a meter
  writing a run line (frame, crowd step, queries, tile builds, garbage collections) to `budget-runs.txt`; a
  `dev/phone-budgets.sh` script that installs the profile build and collects rounds into `specs/F3-101-runs/`, for the
  developer's phone rounds.

## Non-goals
- Combat, health, saving, menus beyond the title and pause; a game made of it.
- Changing demo-ground, demo-arena, Ember Shooter or Tumble Valley.

## User-facing behaviour
On the phone and desktop, the user taps a place and an agent walks there by the right ramp, wades the shallow pool or
goes round it, jumps down the 1 m ledge and never the 3 m one, crosses the bridge or walks under it; closing a door
sends guards round; fifty agents flow through a doorway; on the generated ground red and blue hunters both reach the
player by different ways.

## API sketch
None public: the demo's classes are its own (`NavMeshDemo`, `TowerScene`, `CrowdScene`, `GroundNavScene`,
`AgentPicker`, `DoorSwitch`, `NavBudgetMeter`, `NavDemoRun`), in `dev.ember3d.demo.navmesh`.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** shows the engine's happy paths: bake and read; `NavLevelInput`; `NavCrowd` plus `CrowdSystem`;
  `NavKitBridge.addSystems`; `NavStreamer` with `GroundNavSource`.
- **Names:** the demo follows the naming rules for demos and games (readable classes by scene and role).
- **Units and conventions:** as the engine.
- **Per-frame calls:** the demo's own code makes no garbage per frame (an allocation test over a scene's step).
- **Cost:** measured by the meter.
- **Internal state:** not applicable.
- **Misuse:** a missing baked mesh → the demo builds at loading and says so on screen in the dev build.

## Data model
`levels/tower.gltf` and `tower.navmesh`, `nav/bake.json`, `prefabs/guard.json`, `prefabs/crowd-agent.json`,
`prefabs/crate.json`, `ground/` data as demo-ground's (copied, not shared).

## Dependencies
`ember-core`, `ember-nav`, `kit-gameplay`, `kit-nav`; no `ember-physics` (so the demo's minSdk is the module's, 23 if
S3-04 allows).

## Lifecycle/resource ownership
Each scene owns its mesh, builds worker, crowd and systems and disposes them when left.

## Error handling
As in the API review; scripted runs print a missed budget by name, as Tumble Valley's do.

## Performance considerations
The phase's budgets, on the phone (RMX3461, profile build, three rounds), set finally by S3-04:
| What | Budget |
|---|---|
| Frame, every scene | median 16.7 ms, at most 1% over 20 ms |
| Crowd step, 24 / 50 agents | 1 / 2 ms |
| `findPath` across the Tower | 1 ms median, 3 ms worst |
| Tile added on the main thread | 0.5 ms |
| A moved crate's tile rebuilt and in the mesh | 0.5 s |
| Tower mesh read from bytes | 100 ms |
| Streaming at 8 m/s | every tile within 32 m built |
| Garbage collections | none over 2 ms in a 2-minute crowd run |
| Grid hunters' step ("Ground") | as F3-086 (no worse than before) |

## Worked example
```
./gradlew.bat :demos:demo-navmesh:desktop:run --args="--run crowd --agents 50 --minutes 2 --exit"
```

## Acceptance criteria
1. Each behaviour in "User-facing behaviour" seen on desktop and on the phone (pictures in `specs/F3-101-*.png`).
2. The budgets met in the scripted runs on desktop and in the developer's phone rounds, or misses traced and fixed
   or accepted by the developer, as in F3-094.
3. demo-ground's, demo-arena's and Ember Shooter's navigation tests and runs pass unchanged (the roadmap's exit gate).
4. The Android release and profile builds pass.

## Tests
`TowerPathsTest` (the ramps, ledges, bridge, pool and doors on the baked mesh), `CrowdSceneTest` (50 agents through
the doorway headless), `GroundTeamsTest` (red and blue both reach a still player on a fixed seed), `NavDemoAllocationTest`,
plus the full build.

## Risks/open questions
1. **The Tower level** is made in Blender with the add-on (as the platformer demos' levels); if that takes too long it
   can be a map file over simple glTF blocks instead.
2. **Phone rounds** are the developer's, as for Tumble Valley.
