# S3-05 — Hundreds of animated units

- Time box: 2 days
- Phase: start of Phase 9
- Related spec/ADR: F3-018 and F3-080 (instancing), F3-036 (culling), F3-067 (animation), ADR3-011, S3-07, F3-101
- Status: planned 2026-12-23, for the developer's review; not run

## Question
Can the phone draw and move 200 animated units, and the development PC 500, at 60 frames a second? Yes or no, with
numbers.

## Why it is open
- Skinned models are drawn one by one today: `Model.instanced` leaves them out. In S3-07 the phone needed 21.6 ms for
  540 draw calls and 16.7 ms for 120.
- The crowd on a navmesh takes the phone 4.8 ms a step for 50 agents (F3-101). It cannot carry 200.

## Approach
A throwaway module, `demos/spike-s3-05` (`core`, `desktop`, `android`), with the dummy and its clips. No change to the
engine's modules, no download.
- **Drawing A:** clips baked into a texture of bone matrices (`RGBA32F`, 30 poses a second), read in the vertex shader;
  one instanced draw per model part, with place, turn, clip, time and team colour per unit.
- **Drawing B:** as today, one draw a unit, with view culling; to compare.
- **Detail:** the full model near, a model of about a quarter of the triangles further away, chosen by size on screen.
- **Moving:** flow fields on a `NavGrid` of 128 x 128 cells shared by a group, with neighbours kept apart by a spatial
  grid. Two groups of 100 walk through each other and through a gap of 4 m.
- **Views:** near (about 40 units seen), middle (120), far (all), each with one shadow map and without.

**Where:** desktop and the phone (release build, *Medium*, 30 s a view). The emulator is left out, as since S3-03.

**Success**
- Phone, 200 units, middle view: median frame at most 16.7 ms and at most 1% over 20 ms at the display.
- Phone: moving 200 units at most 2 ms a step, none over 4 ms.
- Desktop: 500 units at 60 frames a second with everything on.
- Baked and blended poses look alike from the height a strategy game is seen from; judged on pictures side by side.

## Out of scope
Blending between baked clips, layers, ragdolls and things in the hand for units; combat; fog of war.

## Finding
Not run yet.

## Consequences
Decides how F3-143 draws, how many units F3-146 and F3-151 promise, and whether outlines are possible for units.
If A fails: B with fewer units, 60 on the phone, and F3-143 becomes detail levels only.
