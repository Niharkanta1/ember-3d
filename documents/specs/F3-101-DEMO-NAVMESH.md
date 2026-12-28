# F3-101 — `demo-navmesh`: agents and crowds on navmeshes

- Status: Implemented 2026-12-21 (I3-1060); desktop meets the budgets, the phone misses the crowd step's (notes at the
  end), accepted by the developer 2026-12-21; the three phone rounds are still the developer's. Approved 2026-12-21, every proposal as written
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

## Implementation notes (I3-1060, 2026-12-21)
- `demos/demo-navmesh`: the scenes `TowerScene`, `CrowdScene`, `GroundNavScene` over `NavDemoScene`; what lives in them,
  without a window and so under test, is `TowerPlay`, `CrowdShow`, `GroundWorld` and `GroundTeams`. No engine or kit code
  was changed.
- **Level:** `make_level.py` writes `levels/tower.gltf`. After changing it run it again, then
  `./gradlew.bat bakeNavMeshes -Pgame=demo-navmesh`; `TowerPathsTest` fails while the baked mesh is old.
- **Characters without physics:** `FloorCharacters` moves `CharacterController`s over heights and planar collision;
  `SurfacePlayer` moves the player with `moveAlongSurface`.
- **Controls:** WASD or the stick; tap the ground to send workers, a worker to pick it, drag with the mouse to pick
  several; E or "Door" at a door; V or "View" for the overlay's drawing; Esc or "Title" to go back.

**Measured** (median / 99th or 95th percentile / worst; the lines are in `F3-101-runs/`)

| Run | Frame, ms (50/95/worst), over 20 ms | Crowd step, ms (50/99/worst) | Search, ms (50/worst) | Tile added; crate in the mesh, ms (50/worst) |
|---|---|---|---|---|
| Desktop tower | 5.5 / 5.6 / 13.2, 0% | 0.07 / 0.31 / 8.4 (10, with walkers) | 0.05 / 0.42 | -; 28 / 50 |
| Desktop crowd of 24 | 5.5 / 5.7 / 35.9, 0.03% | 0.13 / 0.40 / 20.3 | 0.05 / 0.20 | - |
| Desktop crowd of 50 | 5.5 / 5.7 / 24.0, 0.01% | 0.29 / 0.70 / 12.3 | 0.05 / 0.17 | - |
| Desktop ground | 5.5 / 5.7 / 35.8, 0.03% | 0.11 / 0.50 / 2.4 (12, with walkers) | - | 0.11 / 0.32; - |
| Phone tower | 16.6 / 18.8 / 35.6, **1.7%** | **1.61** / 3.14 / 9.3 (10, with walkers) | 0.71 / 1.74 | -; 281 / **1728** |
| Phone crowd of 24 | 16.7 / 19.6 / 29.4, **3.5%** | **2.64** / 6.94 / 13.8 | 0.38 / 1.23 | - |
| Phone crowd of 50 | **16.8** / 19.8 / 30.3, **3.7%** | **4.84** / 10.29 / 13.5 | 0.32 / 1.79 | - |
| Phone ground | 16.7 / 19.2 / 34.4, **2.1%** | **1.94** / 4.86 / 8.1 (12, with walkers) | - | 0.15 / 3.92; - |

Desktop meets every budget. **The phone (one round, profile build) misses those in bold.** It meets the searches, the
tiles (median), the mesh read from bytes (2.5 ms), the streaming (every tile within 32 m, 473 m at 8 m/s) and the garbage
collections (none stopped the game). The grid hunters' step was 0.20 ms median, 2.43 ms worst.
1. *Crowd step: over twice its budget.* Of about 4.9 ms for 50 agents, avoiding each other takes 1.9, neighbours and walls
   1.0, corners 1.0 (Detour's own timers). `Avoidance.LOW` without `optimiseBySight` gave a median of 4.3 instead of 4.7
   ms: settings alone do not reach 2 ms. **Accepted by the developer 2026-12-21** as measured;
   the meter still names it as missed. If a game needs more: a cheaper step in `ember-nav` (planning at 30 Hz, or half
   of the agents each step) as a task of its own.
2. *Frames over 20 ms* are, as in F3-094, uneven times between frames: in the crowd runs as many fixed steps as frames
   ran (7021 and 7023), so hardly any 60 Hz frame was missed.
3. *A crate's tile after 1.7 s* once; a second, shorter run's worst was 296 ms. Not traced.
4. The phone's system refuses `cmd package compile`, so all this is code compiled while running; an app from a store may
   be faster. Not shown.

**Checked**
- Criterion 1 on desktop: `F3-101-tower.png` (workers sent), `-crowd.png`, `-ground.png`; picking, a door and a pushed
  crate tried by clicks and keys. Phone: `F3-101-phone-tower.png`, `-phone-crowd.png`, `-phone-ground.png`.
- `TowerPathsTest`, `CrowdSceneTest` (50 crossings after 21.2 s), `GroundTeamsTest` (red there after 6.3 and 6.7 s,
  blue after 7.2 s, seeds 7 and 11), `NavDemoAllocationTest`, `ArchitectureTest`.
- A tap sends the workers on the phone, too. demo-ground, demo-arena and Ember Shooter pass their tests and start
  without errors on desktop (criterion 3; their scripted runs were not played). The release and profile builds pass (4).
- Not checked: the developer's three phone rounds; doors, crates and picking by finger. On the phone's title the stick
  lies over the buttons' left ends, and "Jump" does something in "Ground" only.

**Deviations**
- The level is written by a script instead of made in Blender (risk 1); figures are simple pawns.
- "Ground" has demo-ground's areas, props and cover, but not its hand-made places and loot: their solids are physics
  bodies. Nothing is shot, so there is a stick to move and none to aim.
- The grid's hunters jump up banks of 1 m, for which the navmesh has no way. Both teams start where one can walk to the
  player, and a blue one without a way starts again near it.
- **2026-12-28 (F3-174):** the crowd plans every 3rd step on Android (`--ei planEvery n`, desktop `--plan-every n`).
  24 agents take 1.11 ms and 50 take 1.92 ms on the phone.
