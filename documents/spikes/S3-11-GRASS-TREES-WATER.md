# S3-11 — Grass, jungle trees and water

- Time box: 2 days
- Phase: Phase 5b, after S3-10 (asked for by the developer 2026-12-18)
- Related spec/ADR: `../specs/GD3-002-PHYSICS-SHOOTER.md` ("The world": themes, "cliffs, rocks and water instead of
  walls"), S3-10 (generated ground), S3-07 (250 render calls on the phone), I3-160 (the water effect),
  `ARCHITECTURE.md` (`ember.render`: instancing and LOD are planned there)
- Status: planned 2026-12-18; approved by the developer 2026-12-18

## Question
Can a generated area be covered with dense grass of several kinds, a jungle of trees, and water (ponds and rivers),
drawn and made while playing on the phone at 60 fps, within S3-07's budget of 250 render calls? What does each cost,
and what does the engine need for it? Yes or no, with numbers.

S3-10 matters here: the phone already drew three areas with 300 props at about 51 fps, so this spike also finds the
draw budget the open world has.

## Approach
A throwaway module, `demos/spike-s3-11` (`core`, `desktop`, `android`), on S3-10's ground (its heights copied in), on
`ember-core` and `ember-physics`; GL ES 3.0 instanced drawing through libGDX (minSdk 29 has it). No change to the
engine's modules. No download: the grass and tree models are made by a script in the module, low-poly.
- **Grass:** 3 kinds (short, tall, flowering), each a few crossed cards or a small low-poly tuft. Scattered by a
  seeded rule by slope, height and distance from the path, thousands per area. One instanced draw per kind and area;
  a wind sway in the vertex shader; thinned with distance and faded out at a range set by quality tier. No collision.
- **Jungle trees:** 4 kinds (broadleaf, palm, tall canopy tree, bush), low-poly, colours from the palette, about 100
  to 200 per area in clusters. Instanced per kind; far trees drawn as a cheaper level of detail (fewer triangles, no
  outline). Trunks get static capsule collision; leaves get none. A tree may only stand on slopes up to 30 degrees and
  off the path.
- **Water:** each area has a water level; ground below it is a pond or a river bed. One flat surface per area with
  the existing water effect (I3-160: scrolling normals, depth fade, foam). Deep water stops the player like a cliff
  (GD3-002); shallow water slows them. Props that fall in float, by Jolt's buoyancy on bodies in a water volume.
- **While playing:** as S3-10, a capsule runs through a row of areas made one step a frame; the new steps (grass,
  trees, water) are timed the same way.
- **Tiers:** the phone runs low-poly tier settings (shorter grass range, fewer trees at full detail); desktop the full.

**Where:** desktop and the phone, release build, three rounds each written down.

**Success**
- The phone holds 60 fps (median frame ≤ 16.7 ms, fewer than 5% over 20 ms) with three areas of grass, trees, water
  and S3-10's props, and at most 250 render calls.
- No step of making grass, trees or water stops a frame for more than 2 ms on the phone (S3-10's consequence 2).
- Grass and trees are placed the same on every device (a hash of their places, as S3-10's heights).
- Props in water float and come to rest; the player is stopped by deep water and slowed in shallow water.

## Out of scope
- Final art, seasons, cutting or burning grass and trees, trees falling, grass that bends under the player.
- Swimming, diving, underwater views, flowing water that pushes bodies, waterfalls.
- The engine's own classes: if the spike says yes, the Phase 5b task list gets tasks with specs for instanced
  scatter (grass and trees), tree LOD, a water area and buoyancy in `ember-physics`.

## Finding
Not run yet.

## Consequences
Written with the finding. Spike code is not merged.
