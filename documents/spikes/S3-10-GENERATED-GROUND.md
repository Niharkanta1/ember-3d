# S3-10 — Generated ground

- Time box: 1 day
- Phase: start of Phase 5b (with S3-09 it decides the Phase 5b task list)
- Related spec/ADR: `../specs/GD3-002-PHYSICS-SHOOTER.md` ("The world", risks 5 and 7), ADR3-006 (the seeded
  generator), F3-038 and F3-039 (generation and streaming), F3-060 to F3-062 (physics, mesh ground)
- Status: run 2026-12-18 on desktop and the phone (release build, three rounds); finding accepted by the developer 2026-12-18

## Question
Can an area of uneven ground, with its mesh, its collision and 100 props, be made while playing on the phone without a
hitch; are its heights the same on every device; and do props placed at rest on its slopes fall asleep? Yes or no, with
numbers.

## Approach
A throwaway module, `demos/spike-s3-10` (`core`, `desktop`, `android`), on `ember-core`, `ember-physics` and xJolt; no
change to the engine's modules. No download.
- **Heights:** a function of the seed and the place only, in integer arithmetic (value noise on a lattice, a few
  octaves, then terraces so that slopes are walkable up to 45 degrees or are cliffs). A path between two gates is
  flattened.
- **An area:** 32 × 32 m at 0.5 m, 65 × 65 heights; a drawn mesh with colours by height and slope; collision both as
  Jolt's height field and as a triangle mesh, to compare.
- **Props:** 100 boxes, barrels and balls from prefabs, scattered by a seeded rule, set on the ground at rest; round
  ones only where it is nearly flat.
- **While playing:** a camera moves over a row of areas; a new area is made ahead and an old one removed behind, spread
  over frames where that helps, with a player capsule walking.
- **Same heights:** a hash of all heights of 20 areas, on desktop and the phone, 64-bit and 32-bit.

**Where:** desktop and the phone, release build.

**Success**
- Making an area never stops a frame for more than 4 ms on the phone; the frame rate stays at 60.
- The hashes match on every device.
- At least 95% of the props are asleep 3 s after the area is made, and none has moved more than 0.5 m.
- The player capsule walks every slope up to 45 degrees and is stopped by the cliffs.

## Out of scope
- The plan of areas and paths (`kit.procgen` has it), themes, hand-made places, the checks on an area.
- The ground's final look, and the enemies' path finding over heights.

## Finding
**Partly.** The heights are the same everywhere, props fall asleep and the capsule walks the slopes it should. But on
the phone, making an area the way the engine can today (collision as triangle meshes) takes up to 19 ms in one frame,
against the 4 ms allowed. Jolt's height field makes the same collision in 0.7 ms. The other steps need to be cut
smaller too. And the phone draws this scene at about 51 fps even when nothing is being made.

**What was built.** `demos/spike-s3-10`: heights from integer value noise (4 octaves, terraces of 2.5 m, a flattened
path), areas of 32 × 32 m at 0.5 m (65 × 65 heights), coloured by path, slope and height. Three areas are kept, and
the one ahead is made one step a frame: heights; the drawn mesh; collision as four quarter meshes on four frames; then
props, 25 a frame. 100 props an area: boxes on ground up to 30 degrees, balls where it is within 2 degrees of flat,
barrels within 5 degrees. A capsule runs along the path through 10 areas at 8 m/s; then it walks up slopes found in the
ground. Jolt's height field of one area is made alone and timed, since the engine has no such shape.

**Numbers** (desktop; the phone in three rounds, release build):

| | Desktop | Phone, rounds 1 / 2 / 3 |
|---|---|---|
| Heights of 20 areas: hash | `9cc8ca466675c3a4` | `9cc8ca466675c3a4` in all three |
| Heights, a whole area alone | 0.40–0.47 ms | 2.17 / 2.68 / 2.16 ms |
| Start: 3 areas with 300 props at once | 40–47 ms | 93 / 107 / 94 ms |
| Step: heights, median / worst | 0.33 / 0.79 ms | 3.49/4.22, 4.10/6.62, 3.79/6.75 ms |
| Step: drawn mesh | 1.50 / 1.65 ms | 2.66/3.38, 3.73/4.69, 3.94/5.96 ms |
| Step: collision, one quarter mesh | 1.80 / 1.98 ms | 9.52/18.96, 9.09/18.94, 9.54/18.82 ms |
| Step: 25 props | 0.38 / 0.76 ms | 2.92/6.60, 2.96/5.79, 2.91/7.05 ms |
| Collision as one whole mesh (before it was split) | 6.8–7.0 ms | not run |
| Jolt height field of one area, median / worst of 5 | 0.38–0.45 / 0.96–1.49 ms | 0.72/1.34, 0.82/1.45, 0.72/1.41 ms |
| Frames with no step: median, over 20 ms, worst | 0.5 ms, 1 of 2136, 32.2 ms | 19.5 ms in all; 684, 673, 711 of about 1785; 33.4, 32.9, 37.6 ms |
| Frames with a step: median, over 20 ms, worst | 1.8 ms, 0, 4.1 ms | 20.4, 20.1, 20.2 ms; 45, 43, 44 of 81; 33.4, 32.9, 34.6 ms |
| Props asleep 3 s after their area (11 areas) | 100% in every area | 100% in every area, all rounds |
| Furthest a prop moved: median of areas / worst | 0.10 / 0.41 m (boxes 0.41, balls 0.05, barrels 0.03) | 0.10 / 0.42 m (boxes 0.42, balls 0.05, barrels 0.03) |
| The runner (speed 8): slowest second / median | 6.9 / 7.8 m/s | 6.9 / 7.8 m/s |
| Slopes walked up: ≤ 30°, 30–45°, 45–60°, steeper | 6/6, 6/6, 5/6, 0/5 | the same in all rounds |

Ground cells by slope: 79.2% up to 30 degrees, 11.3% 30–45, 7.5% 45–60, 2.0% steeper (the same everywhere).

**Against the success criteria**
- *No frame stopped more than 4 ms on the phone:* **no.** Collision as quarter meshes takes 9–19 ms a quarter; heights,
  mesh and props steps reach 4.2–7 ms at worst. Collision as a height field (0.7 ms, worst 1.45) would pass.
- *60 fps on the phone:* **no, but not because of the making.** With no step the median frame is already 19.5 ms
  (about 51 fps). Three areas and 300 props with outlines and shadows are drawn; the number of render calls was not
  counted; with about 300 objects, each with an outline, it is most likely above S3-07's budget of 250 calls on the
  phone. A step adds less than 1 ms to the median frame. *Corrected by S3-11 (2026-12-18):* the calls were not the
  cause. The 300 props are 33 calls and 0.2 ms on the phone; bare ground alone takes 18.5 ms there, against 16.7 ms
  for an empty frame.
- *The hashes match:* **yes** on desktop (64-bit JVM) and the phone (arm64). No 32-bit device was run; the heights use
  only Java `int` and `long` arithmetic, which the language defines the same on every JVM and ART.
- *95% asleep after 3 s, none moved more than 0.5 m:* **yes,** 100% and 0.42 m at worst.
- *Walks every slope up to 45 degrees, stopped by cliffs:* **yes,** 12 of 12 up to 45, 0 of 5 cliffs. Between 45 and 60
  degrees 5 of 6, as the capsule's 50-degree limit allows.

**What changed on the way** (deviations from the approach):
- Collision as one mesh took 7 ms on desktop, so it was split into four quarter meshes made on four frames.
- Barrels were capsules at first; they stood on a round end, toppled and rolled up to 10 m. They became an eight-sided
  prism hull, since the engine has no cylinder shape.
- Balls rolled up to 3.8 m on gentle slopes; they now go only where the ground is within 2 degrees of flat, with more
  spin damping.
- The height field is only timed, not walked on: `ember-physics` has no height-field shape.

Pictures: `S3-10-desktop.png`, `S3-10-phone.png` (the phone, round 1).

## Consequences
Accepted by the developer 2026-12-18:
1. **A height-field shape in `ember-physics`** (`RigidBody` shape `HEIGHT_FIELD`, static, from a grid of heights and a
   cell size). It makes a whole area's collision in under 1.5 ms on the phone, where one quarter mesh takes 9–19 ms. A
   task in Phase 5b; no xJolt type leaves `ember-physics`.
2. **Making an area is cut into steps of at most about 2 ms on the phone:** heights in strips (for example 4 strips of
   16 rows), the drawn mesh in two halves, props 10 a frame. With the height field, an area takes about 12–15 frames,
   about a quarter of a second, well before the player can reach it (an area is 32 m; the runner covers it in 4 s).
3. **The heights rule stays integer-only** and gets a test of fixed hashes, so that a change shows at once.
4. **A cylinder shape** for barrels and logs, or a prism hull made by the engine from a radius, height and side count.
5. **Props:** round ones only on flat ground, boxes up to 30 degrees, everything 1.2 m apart and off the path, as here.
6. **A drawing budget for the open world, measured in the Phase 5b slice:** at most 250 render calls on the phone (as
   S3-07), so props far away are merged or dropped, and the number of areas drawn is set by quality tier.

Spike code is not merged.
