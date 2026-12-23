# S3-05 — Hundreds of animated units

- Time box: 2 days
- Phase: start of Phase 9
- Related spec/ADR: F3-018 and F3-080 (instancing), F3-036 (culling), F3-067 (animation), ADR3-011, S3-07, F3-101
- Status: run 2026-12-23 on desktop and the phone (release build); finding accepted by the developer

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
**Yes, for both.** The phone draws and moves 200 baked units at 60 frames a second in every view, with a shadow map. The
desktop needs about 0.3 ms a frame for 500.

![Baked units left, the engine's animators right; near and middle view](S3-05-desktop.png)

**Phone** (RMX3461, Adreno 642L, *Medium*: scale 0.75; 200 units; pictures at the display):

| Way, view, seconds | Over 20 ms | CPU a frame, median / 95% | Draw calls | Seen at most |
|---|---|---|---|---|
| Baked, middle, 30 | 0.06% | 5.0 / 6.4 ms | 3 | 135 |
| Baked, middle, shadow, 30 | 0% | 5.6 / 6.4 ms | 3 + 3 | 146 |
| Baked, near and far, with and without shadow, 8 each | 0% | 4.6 to 5.8 ms | 2 to 3 | 57 to 200 |
| Baked, middle, shadow, no detail levels, 8 | **18.6%** | 4.7 / 6.9 ms | 2 | 150 |
| Engine's animators, middle, 8 | 1.9% | 10.5 / 22.0 ms | 152 | 154 |
| Engine's animators, middle, shadow, 8 | **28.2%** | 10.7 / 29.2 ms | 152 | 154 |
| Engine's animators, far, shadow, 8 | 6.7% | 10.8 / 27.7 ms | 200 | 200 |
| Baked, 500 units, three views, shadow, 8 each | 0% | 5.4 to 6.1 ms | 2 to 3 | 75 to 408 |
| Baked, 500 units, all in one crowd, shadow, 8 | **9.9%** | 6.3 / 9.9 ms | 3 | 500 |

The median was 16.7 ms in every row. An empty field takes 4.3 ms of CPU. The GPU's times (10 to 14 ms) say little, as
the phone lowers its clock when it has time to spare.

**Desktop** (RTX 4070, *High*, 500 units, shadow): baked 0.21 to 0.28 ms a frame, animators 1.2 to 2.4 ms.

**Moving,** two groups of 100 towards each other through a gap of 4 m, 1 m cells, 128 x 128:

| | Median | 99% | Worst |
|---|---|---|---|
| Phone, fields made with 4000 cells a step each | 0.92 ms | 2.1 ms | **11.8 ms** |
| Phone, 1000 cells | 0.97 ms | 2.4 ms | **5.7 ms** |
| Phone, 400 cells | 1.07 ms | 2.2 ms | 4.0 ms |
| Desktop, 200 units | 0.04 ms | 0.13 ms | 1.1 ms |
| Desktop, 500 units | 0.10 ms | 0.27 ms | 0.5 ms |

On the desktop all units arrived in 20 of 20 starts, 200 within 19 s and 500 within 25 s.

**Success, one by one**
- Phone, drawing: met.
- Phone, moving: met with 400 cells a step for each field, with nothing to spare at worst (3.98 ms). Two fields were
  made at a time, not four. A new field is then ready after about 0.7 s; until then the old one serves.
- Desktop: met.
- Looks: poses are alike in pictures side by side. The developer has not judged them.

**Surprises**
- **30 poses a second are too few for quick clips:** corners are up to 37 mm off in the chop, 5 mm in walking. With 60
  it is 5 mm and 1 mm, for twice a small texture (0.1 MB for three clips of 20 bones).
- **Detail levels matter most on the phone,** more than draw calls. The dummy has 3760 triangles.
- **Models simplified by a script look blotchy,** as the pictures show. Simpler models have to be made.
- **Units got caught on corners:** a flow field goes from cell to cell and knows no width. Pushing them to their cell's
  middle solved it.
- Mixing two poses costs the phone nothing that could be measured.
- Baking three clips took the phone 0.15 s.

**Not checked:** how it looks on the phone's screen; memory freed again after an Android context loss; garbage; heat
over minutes. The units' shadow map was drawn for its cost but not laid on the ground, as the engine leaves instanced
models out of its own; F3-143 has to add that. Those who walk against each other may stand in each other up to half
their width; how often they do was not counted (F3-146, criterion 3).

## Consequences
- **F3-143** goes on as planned, with 60 poses a second and at most 1000 triangles for the middle level.
- **F3-146** goes on with flow fields: 800 cells a step for all fields together, as measured with two, and the push off
  corners.
- **F3-151** keeps 200 units on the phone and 500 on the desktop. Up to 500 hold on the phone too, unless they all stand
  in view.
- Outlines stay off for units; they were not measured.
- The spike's code (`demos/spike-s3-05`) stays apart and is not merged into the engine.
