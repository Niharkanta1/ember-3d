# F3-156 — Many lights at once

- Status: Implemented 2026-12-24 (approved by the developer 2026-12-23 with the proposed defaults; the result is not
  reviewed by the developer yet)
- Phase: 10
- Module / package: `ember.render`
- Depends on: S3-06, F3-013, F3-153
- Tasks: I3-1630

## Goal
Sixty lamps in a hall light everything they reach. Nobody counts lights per object any more.

## Scope
- **Clustered forward,** as S3-06 found (ADR3-015).
- **Blocks:** the view is cut into 16 x 9 x 24 blocks. Each frame the CPU lists the lights of each block into textures
  (GL 3.3 has neither compute shaders nor storage buffers).
- **All shaders with the feature `lit`** read the list through the same chunk, `ember/lights.glsl`: PBR, toon, terrain,
  and those of games, without a change to their files.
- **Up to 256 lights** in view, and 131 072 entries in all lists together; no limit for one block (S3-06 counted 71).
  If there are more, the weakest go first, and dev says so once.
- **Lights by real units** as a choice: `lumens` for lamps, `lux` for the sun; `range` follows from it.
- The editor's light count of the Map panel shows the fullest block; `guide/editor/environment.md`.

## Non-goals
Area lights, light through coloured glass, fog that catches the light (F3-166).

## API sketch
```java
// PointLight and SpotLight, new
public void lumens(float lumens);                        // sets intensity and range
// Lighting, new
public int mostLights = 256;                             // in view; fewer on weaker levels
```
Everything else stays: `PointLight`, `SpotLight` and `DirectionalLight` are used as before.

## Performance
60 lights: at most 2 ms GPU more than 8, and 0.4 ms CPU for the lists. 256 lights: at most 1 ms CPU. No garbage.

## Fallback
`LOW_POLY` keeps its fixed slots; its shader variants do not change. F3-167 measures more lamps on
the phone.

## Acceptance criteria
1. A floor of one single mesh with 60 lamps above it is lit by all of them.
2. No light jumps or is cut off at the edge of a block; judged on a slow camera run.
3. PBR, toon, terrain and one custom shader of `demo-shaders` give the same picture as with slots, for up to 8 lights.
4. Adding and removing lights compiles no shader.
5. Transparent things are lit by the same lights.

## Tests
`LightBlocksTest` (lists against a slow check by hand, seeded), picture tests (1, 3, 5), a timed run (2, 4).

## Risks and questions
- Reading lists from textures needs care on old drivers. Only GL 3.3 is asked for, and S3-06 tries NVIDIA and AMD.
- **Proposed default:** no deferred way beside it. Two ways would double every shader.

## Implementation notes (I3-1630, 2026-12-24)
**How it works**
- `LightBlocks` makes the lists without OpenGL, for each view anew: also for views beside the main one and for the six
  sides of a probe's picture. `LampLists` uploads them as two textures: numbers for blocks and lists (four lamps in
  each), and a row for each lamp with its place, colour, cone and shadow.
- A pixel finds its block from its place in the world, not on the screen. So the weapon layer with its own field of
  view, views without perspective and other render scales need nothing of their own.
- `ember/lamps.glsl` is part of `ember/lights.glsl`. PBR, toon, the terrain with pictures, water, grass and the shaders
  of games got it without a change to their files.
- Lamps' shadows (F3-155) are read in the same loop, so the uniforms for each model are gone, and all models share one
  environment.
- `lumens` and `lux`: an intensity of 1 stands for 10 candela or 10 lux. The range ends where a new `PointLight`'s does.

**Deviations**
1. **Lamps fade out over the last third of their range** on `SEMIREALISTIC`; at half the range 1 % is missing. With
   slots they had no end inside a model, and a list without a fade would show the edges of blocks.
2. `ember.ground` and `ember.terrain`, which had no lamps at all, get them on this tier.
3. Instanced models get lamps too. With slots they had none.
4. Added: `GraphicsSettings.mostLights` (64, 128, 256), `Renderer.mostLampsLastFrame()` and `runLightChecks`.
5. The Map panel turns yellow from 60 lamps on one part of the picture. `lumens` and `lux` are for code only.
6. Shaders that loop over `u_pointLights` themselves see no lamps on this tier (ADR3-015). Searched: only the old
   `spike-s3-01` has one.

**Checked** (`gradlew :demos:demo-shaders:desktop:runLightChecks`, all passed)
| Criterion | Result |
|---|---|
| 1, 2 | A floor of one mesh under 48 point and 12 spot lights, 90 steps of a walk with turns: 1.5 million values against what Java works out from the lamps, 0.7 of 255 off at most. With slots it was 220 |
| 3 | PBR, toon, a game's shader and a transparent one under 8 lamps, before and after: 12 of 3.7 million values differ, by 1. The ground and terrain shaders: see deviation 2 |
| 4 | From 0 to 400 lamps and back, no new shader variant |
| 5 | A pane under 20 lamps: 138 of 255, worked out 138 |

`LightBlocksTest` checks about 80,000 seeded points in four views and 20,000 without perspective. The nine pictures of
`demo-shaders` on `LOW_POLY` are the same files, byte by byte.

**Time** (RTX 4070, 2560 x 1440, 100 balls on a floor, all lamps within 40 m)
| Lamps | Most in a block | Graphics card | More than with 8 | Processor, more than with none |
|---|---|---|---|---|
| 8 | 6 | 0.22 ms | | 0.02 ms |
| 60 | 22 | 0.41 ms | 0.2 ms (budget 2 ms) | 0.1 ms (0.4 ms) |
| 256 | 88 | 1.14 ms | 0.9 ms | 0.6 ms (1 ms) |

**Open**
- Not tried on AMD or Intel in the engine; the spike ran the same kind of lists on the small Radeon.
- Under a sun of 100,000 lux the picture was not looked at.
- Not reviewed by the developer yet, nor is the guide page.
- Full build with the Android apps and the check for old Android versions: 3,361 tests, 1 failed under load,
  `NavChangesBenchmarkTest`; the build of `ember-nav` alone passed afterwards.
