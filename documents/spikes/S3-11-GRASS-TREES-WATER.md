# S3-11 — Grass, jungle trees and water

- Time box: 2 days
- Phase: Phase 5b, after S3-10 (asked for by the developer 2026-12-18)
- Related spec/ADR: `../specs/GD3-002-PHYSICS-SHOOTER.md` ("The world": themes, "cliffs, rocks and water instead of
  walls"), S3-10 (generated ground), S3-07 (250 render calls on the phone), I3-160 (the water effect),
  `ARCHITECTURE.md` (`ember.render`: instancing and LOD are planned there)
- Status: planned and approved 2026-12-18; run 2026-12-18 on desktop and the phone (release build, three sets of
  three rounds); finding accepted by the developer 2026-12-18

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
**Yes for how it looks and behaves, no for the phone's frame rate as built.** Dense grass of three kinds, a jungle of
four tree kinds and ponds all work, are placed the same on every device, and cost few draw calls (75 with everything).
Props float and the walker is kept out of deep water. A see-through window lets the player be seen behind trees, at no
measurable cost. But the phone does not hold 60 fps: its graphics chip is nearly full with the bare ground at full
resolution (18.5 ms), grass adds about 5 ms, and making grass while playing takes 29–38 ms in one frame.

**What was built.** `demos/spike-s3-11` on S3-10's ground, with a water level of 2 m (21% of the start areas under
water, 15% deep).
- **Grass:** short, tall (in meadows) and flowering, tried on a 0.4 m lattice, not under water, on the path or steeper
  than 40 degrees: about 3,200 tufts of 5 blades an area. Each kind of each area is one mesh (a slot rewritten while
  playing), drawn with a shader of the spike's own (`grass.vert`): wind sway weighted from root to tip, and blades
  sinking away beyond a range. The slots are made by `make_models.py` and are not in git (36 MB).
- **Jungle trees:** broadleaf, palm (mostly near water), tall canopy and bush, tried on a 1.6 m lattice, thick where a
  slow noise says jungle: about 100 an area. Each tree is an entity with an instanced `Model` and, except bushes, a
  static capsule for its trunk.
- **Water:** one square per area at the water level with the engine's `ember.water` material. The walker is slowed in
  water (to half at 0.6 m) and a step that would end deeper than 0.9 m is not taken. Props in water get a lift by the
  water they displace and drag, applied by the spike each frame.
- **The see-through window** (asked for by the developer during the spike): the trees' shader (`tree.frag`, toon plus
  the window) cuts a window where a tree lies between the camera and the player. Its shape is a mask picture
  (`windowMask`: white open, black closed) laid over a circle `windowRadius` wide at the player, the same size on screen
  wherever the tree is. `windowStyle` says how it shows: 0 smooth (the tree turns see-through by the mask), 1 dithered
  (a fixed screen pattern removes more pixels the more open, so it looks half see-through without blending), 2 cut (a
  hard edge in the mask's shape). Two masks were made: a soft circle and a leafy edge. The game sets the window's
  centre (`focus`) on the shared tree materials each frame, which reaches every instanced tree.

**Numbers** (desktop; the phone, release build, rounds 1 / 2 / 3):

| | Desktop | Phone |
|---|---|---|
| Heights of 20 areas: hash | `1ed61e41f282a314` | the same in all nine rounds |
| Grass and trees of 20 areas: hash | `5157fc3207cd191c` | the same in all nine rounds |
| Placing grass and trees, a whole area | 1.5 ms | 5.2–7.3 ms |
| Start: 3 areas with everything and 300 props | 64–70 ms | 140–205 ms |

Frames standing still over the same three areas (phone: median frame, opaque trees; draw calls the same everywhere):

| View | Draw calls | Phone, rounds 1 / 2 / 3 |
|---|---|---|
| Nothing drawn, no caption | 2 | 16.6 / 16.7 / 16.7 ms (60 fps) |
| Ground only, no caption | 8 | 18.4 / 18.5 / 18.5 ms |
| Ground only | 10 | 18.6 / 18.6 / 18.6 ms |
| + 300 props (S3-10) | 43 | 18.8 / 18.8 / 18.9 ms |
| + short grass only (38% of the blades) | 49 | 20.5 / 20.4 / 20.4 ms |
| + all grass (39,000 blades) | 61 | 24.4 / 23.5 / 23.7 ms |
| + trees | 68 | 27.0 / 24.7 / 24.8 ms |
| + water (everything) | 75 | 27.2 / 25.5 / 25.2 ms |
| everything, props instanced | 45 | 27.4 / 25.6 / 25.4 ms |
| grass, trees and water, no props | 42 | 26.9 / 25.1 / 25.2 ms |

Desktop frames were 0.7–1.0 ms in every view. With the tree materials alpha blended (so the smooth window can fade),
the phone's view with trees went to 44.0–44.8 ms and everything to 44.5–45.4 ms: about 20 ms more.

Making areas while running (median / worst ms of one step):

| Step | Desktop | Phone, rounds 1 / 2 / 3 (second set) |
|---|---|---|
| Heights | 0.31 / 0.74 | 4.13/6.57, 4.44/6.65, 6.39/9.65 |
| Ground mesh | 1.55 / 1.77 | 5.41/7.75, 5.38/7.44, 5.48/7.60 |
| Collision, a quarter mesh | 1.79 / 3.59 | 12.35/31.62, 11.23/26.66, 10.54/30.69 |
| Water | 0.01 / 0.01 | 0.02–0.03 / 0.03–0.05 |
| Grass of one kind: fill (placing and writing) | 1.59 / 1.90 with the upload | 28.67/45.93, 37.71/44.53, 33.43/45.74 |
| Grass of one kind: upload | (above) | 0.68/0.90, 0.68/0.76, 0.66/1.24 |
| Trees, 5 rows of the lattice | 0.19 / 0.47 | 3.84/10.24, 4.06/12.44, 3.97/12.65 |
| Props, 25 | 0.30 / 1.12 | 2.96/16.25, 3.07/14.75, 2.49/12.38 |

Running frames on the phone (second set): median 26.8–28.4 ms without a step and 28.0–28.4 ms with one.

The see-through window, the player standing behind a canopy tree (phone, third set, trees blended in that set):

| Window | Phone, rounds 1 / 2 / 3 | Desktop |
|---|---|---|
| Off | 24.5 / 24.5 / 24.2 ms | 0.7–0.8 ms |
| Smooth, soft circle | 24.0 / 24.0 / 24.1 ms | the same |
| Dithered, soft circle | 24.2 / 24.2 / 24.1 ms | the same |
| Cut, leafy edge | 23.9 / 24.1 / 24.0 ms | the same |
| Dithered, leafy edge | 24.3 / 24.4 / 24.4 ms | the same |

Water and props (the same on desktop and in all phone rounds):
- 8 props dropped 1.5 m above deep water: all 8 floating at rest after 6 s, centres within 0.02 m of the surface,
  moving at most 0.02 m/s over the last second.
- 5 walks straight at deep water: the feet never stood deeper than 0.68 m (deep is 0.9 m). Wading deeper than 0.15 m:
  5.1–5.5 m/s against 8 on dry ground.
- Props 3 s after their area: 100% asleep in all 10 areas; the furthest moved 0.81 m (S3-10: 0.42 m), one prop near
  trees or a shore.

Pictures: `S3-11-desktop.png`, `S3-11-phone.png` (the phone, first set); the window on desktop:
`S3-11-window-smooth.png` (blended trees), `S3-11-window-dithered.png`, `S3-11-window-cut-leafy.png`; and on the
phone, the leafy cut window: `S3-11-phone-window.png`.

**Against the success criteria**
- *60 fps on the phone with everything, at most 250 render calls:* **no**, though the calls are far under (75). The
  phone is bound by its graphics chip at full resolution: bare ground already costs 18.5 ms; grass adds 5 ms (short
  grass alone 1.6 ms), trees 1–2.6 ms, water under 1 ms, props 0.2 ms.
- *No step of making grass, trees or water over 2 ms on the phone:* **no** for grass (29–38 ms, almost all in the Java
  placing loop, which scans the whole lattice once for each kind; the upload is 0.7 ms) and trees (4 ms, worst 12.7);
  **yes** for water (0.03 ms).
- *Grass and trees placed the same on every device:* **yes**, the same hashes on desktop and the phone.
- *Props in water float and come to rest; the player is stopped by deep water and slowed in shallow:* **yes.**

**Found on the way**
- **A see-through window costs nothing measurable** in any style; it needs no blending in its dithered and cut styles.
  The smooth style needs the trees' material to blend, and blending every tree cost the phone about 20 ms a frame.
- **Grey mask pictures read as black.** libGDX loads an 8-bit grey PNG as an alpha-only texture, so a shader reading
  its red channel gets 0 and the window never opened; no error was shown. The masks are now stored as RGB.
- **`Material.setBlend` while playing did not reach instanced models:** the smooth style showed only the cut centre
  until the blend was set in the material's file.
- **S3-10's guess about props was wrong:** the 300 props are 33 draw calls and 0.2 ms on the phone; S3-10's 51 fps was
  the ground and the screen's resolution, not the number of calls (a note is added to S3-10).
- Tall trees between the camera and the player hid the view from above; the window is the answer.
- Instanced trees cast no shadow (as `Model.instanced` says), which shows under canopies.

## Consequences
Accepted by the developer 2026-12-18:
1. **Ground cover in the engine** (a Phase 5b task with a spec): grass as an instanced tuft model per kind with a small
   per-instance record (place, size, turn, tint) instead of rewritten meshes, so that adding an area writes a few
   kilobytes; placement of all kinds in one pass over the lattice, spread over frames at under 2 ms each; wind and fade
   in the engine's own grass shader; density and range by quality tier (on the phone, for example, short grass near the
   camera only).
2. **A see-through window as an engine feature** for any shader that lists it: mask texture, style (smooth, dithered,
   cut), radius and a focus point the game sets once a frame (for example from the camera's target). Dithered is the
   default; smooth only with blended materials, which the phone cannot afford for every tree, so the engine would blend
   only the instances inside the window, or keep smooth to the desktop tier.
3. **Water areas in the engine:** a component with a level and the depth that stops characters, slowing characters
   that wade, and buoyancy and drag for bodies in it, applied inside the physics step by `ember-physics` (Jolt has a
   buoyancy impulse) rather than once a frame as here.
4. **The phone's frame budget is the screen, not the calls:** the bare ground costs 1.8 ms over an empty frame and the
   phone's resolution leaves no room for grass. Before Phase 5b's world is built, measure a render scale by quality tier
   (drawing the world at, say, 70% of the screen's size) and cheaper ground shading; neither was measured here.
5. **Trees:** instanced, with static capsules for trunks, about 100 an area cost 1–2.6 ms on the phone. Tree steps cut
   to 2 rows a frame. Trees near the player cast no shadow when instanced: a decision for the look (a blob shadow, or
   not instancing the nearest trees).
6. **Two engine fixes:** a grey PNG used as a material's texture should be read as grey (or the loader warns), and
   `Material.setBlend` while playing should reach instanced models; each is a small task with a test.

Spike code is not merged.
