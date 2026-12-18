# S3-10 — Generated ground

- Time box: 1 day
- Phase: start of Phase 5b (with S3-09 it decides the Phase 5b task list)
- Related spec/ADR: `../specs/GD3-002-PHYSICS-SHOOTER.md` ("The world", risks 5 and 7), ADR3-006 (the seeded
  generator), F3-038 and F3-039 (generation and streaming), F3-060 to F3-062 (physics, mesh ground)
- Status: planned 2026-12-18, under the developer's approval of GD3-002's steps (2026-12-18)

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
Not run yet.

## Consequences
Written with the finding. Spike code is not merged.
