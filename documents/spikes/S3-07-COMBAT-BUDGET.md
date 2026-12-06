# S3-07 — The first game's combat budget on the emulator

- Time box: 2 days (used: half a day)
- Phase: start of Phase 2 (it decides the Phase 2 task list)
- Related spec/ADR: ADR3-005 (planar collision), ADR3-008 (grid navigation), ADR3-009 (the first game), F3-018
  (instancing and decals)
- Status: run 2026-12-06 on desktop, the API 23 emulator and the developer's phone; finding taken as proposed under
  the developer's standing approval of 2026-12-04, for the developer's review

## Question
Can the low-poly tier run the first game's combat load at a 60 Hz fixed step on the API 23 emulator: 300 projectiles
(instanced), 60 enemies moving on a flow field over a 64 x 64 grid, 100 decals and planar collision? Yes or no, with
the numbers, and where the time goes.

## Approach
A throwaway module, `demos/spike-s3-07` (`core`, `desktop`, `android`), with launchers copied from `demo-viewer`.
- **Arena:** 32 x 32 m. The floor is 64 instanced tiles and the outer walls are 32 instanced wall pieces. Inside are
  16 blocks (2 x 2 m) and 4 barrels, each drawn on its own with an outline. All models are from the developer's KayKit
  "Prototype Bits" pack (CC0, `assests/`), so the scene uses real game art.
- **Prototype collision** (`ArenaCollision`, the model for `ember.collision`):
  - static boxes in a uniform 1 m grid;
  - circles pushed out of boxes in up to three passes, so they slide along walls;
  - movers hashed into the same grid every step, for separation and projectile hits.
- **Prototype flow field** (`ArenaGrid`, the model for `ember.navgrid`):
  - a 64 x 64 grid of 0.5 m cells, with the blocks grown by the enemy radius;
  - a 4-neighbour breadth-first distance field, rebuilt when the player enters another cell;
  - each mover takes the lowest of its 8 neighbours, with no corner cutting.
- **Load:**
  - 60 enemies follow the field, push each other apart and slide along blocks.
  - 300 projectiles are alive all the time. Half are fired by the player in a turning spray, half by enemies at the
    player.
  - Projectiles hit blocks, which leaves a scorch decal (at most 100), and enemies (a hit flash; three hits respawn
    the enemy).
  - The player walks a figure-eight on its own, and the top-down camera follows it.
- **Enemy looks** (tap or M cycles them):
  1. the KayKit dummy (`Dummy.glb`: skinned, 41 joints, 8 mesh parts) with outlines;
  2. the dummy without outlines;
  3. a one-part model (the barrel).
- **Measured:**
  - every 5 seconds the log gets the frame time, the cost of each part of the fixed step (flow field, enemies,
    projectiles; the time of one flow-field rebuild) and the render calls;
  - the debug overlay gives the engine time. The phone's numbers are from the overlay; its logcat shows no app lines,
    as in Phase 1.
- **Success:** the step's logic fits easily in 16.7 ms on the emulator, and the frame budget and its limits are
  known.

## Out of scope
- Animation playback: the enemies stand in their bind pose. The engine has no playback until Phase 2, and the cost
  of 30 animated characters is spike S3-03's question.
- Particles and sound.
- The real `ember.collision` and `ember.navgrid` APIs. The prototypes only measure.

## Finding
- **Answer: yes for the logic; the frame budget is decided by draw calls, not by the simulation.**
  - All of the step's logic costs about 0.15 ms on the emulator (flow field, 60 enemies, 300 projectiles). One
    full flow-field rebuild costs 0.15–0.38 ms.
  - With a one-part enemy model (120 render calls) the phone holds 60 fps. With the 8-part dummy and outlines (1020
    render calls) it drops to 34 fps.
- **Evidence:**

  | Where | Enemy look | Render calls | Frame | Engine (overlay) | Logic per fixed step |
  |---|---|---|---|---|---|
  | Desktop, RTX 4070, vsync 180 Hz | any of the three | 120–1020 | 5.55 ms (180 fps) | 3.2 ms (1020 calls) | flow 0.002 ms, enemies 0.014 ms, projectiles 0.015 ms |
  | `ember-api23` emulator, 1920 x 1080 | dummy + outline | 1020 | 21.1–21.7 ms (46–47 fps) | 20.5 ms | flow 0.02 ms (0.15–0.29 ms per rebuild), enemies 0.06 ms, projectiles 0.07 ms |
  | `ember-api23` emulator | dummy | 540 | 17.9–27.8 ms | — | the same |
  | `ember-api23` emulator | one part | 120 | 22.4–23.6 ms (42–45 fps) | 3.1 ms | the same |
  | Developer's phone, 2340 x 1080 | dummy + outline | 1020 | 29.2 ms (34 fps) | 28.6 ms | — |
  | Developer's phone | dummy | 540 | 21.6 ms (46 fps) | 21.1 ms | — |
  | Developer's phone | one part | 120 | 16.7 ms (60 fps, vsync) | 15.9 ms (vsync wait included) | — |

  Screenshots: `S3-07-desktop.png`, `S3-07-emulator-dummy-outline.png`, `S3-07-emulator-one-part.png`,
  `S3-07-phone-dummy-outline.png`, `S3-07-phone-one-part.png`.
- **Where the time goes:**
  - Each character part is drawn three times: once for colour, once for its outline and once into the shadow map.
    The 8-part dummy is therefore 24 draw calls per enemy, and 60 enemies make about 900 of the 1020 calls.
  - On the emulator the engine time follows the render calls: 20.5 ms at 1020 calls and 3.1 ms at 120.
  - With 120 calls the emulator's frame (22–23 ms) is its own GPU path, as with the empty scene in F3-009 (24.8 ms).
    It is recorded, not enforced.
- **Surprises:**
  1. **Skinning was capped at 12 bones.** That is gdx-gltf's default, and the KayKit character has 41 joints; the
     first run failed with "too many bones: 41, max configured: 12". The cap is now 48 (`WorldPass.MAX_BONES`).
     48 bones use 192 vertex uniform vectors, inside the 256 every OpenGL ES 3.0 device has. The fix stays: the
     Phase 2 animation task needs it, and its spec records it.
  2. **KayKit characters are 8 mesh parts with one material.** Artists' characters are often split this way, which
     makes the part count the biggest cost in a crowd.
  3. **Fixed steps were dropped at start** (9 on desktop, 39 on the phone) while shaders compiled during the first
     frames. `materials().warmUp` was called, but the skinned and instanced variants of models that are not yet drawn
     are only known once they are drawn.

## Consequences
1. **New Phase 2 task: merge model parts at load time.** Parts of a model that share a material and a skin become
   one mesh, so the dummy goes from 8 parts to 1 (`IMPLEMENTATION_PLAN.md`, I3-305). It lands before the arena demo.
2. **Phase 2 budget, low-poly tier:** at most **250 render calls** in the arena on the phone. The phone held 60 fps
   at 120 calls and 46 fps at 540. The overlay's render calls are the number to watch, and `demo-arena`'s spec
   records them.
3. **Enemies in the first game** are one-part models with outlines (3 draws each), or instanced where they need no
   per-entity effects. 60 enemies then cost about 180 calls.
4. **Logic needs no special budget work:** grid collision and a breadth-first flow field rebuilt on cell change are
   far inside the budget. ADR3-005 and ADR3-008 stand. `ember.navgrid` keeps 8-neighbour reading over a
   4-neighbour field, as prototyped, with a weighted (diagonal) field as an option in its spec.
5. **Warm-up:** `materials().warmUp` should also compile the skinned and instanced variants of models in the world
   (a follow-up in the animation task's spec).
6. **The bone cap** (48) stays in `ember-core`, recorded in the animation spec (F3-033).
7. **Spike code is not merged into the engine.** `demos/spike-s3-07` stays in `demos/` as a measuring scene until
   `demo-arena` replaces it, as `spike-s3-01` did; it is in `settings.gradle` so it keeps building.
