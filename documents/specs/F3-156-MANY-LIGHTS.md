# F3-156 — Many lights at once

- Status: Ready; approved by the developer 2026-12-23 with the proposed defaults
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
