# F3-157 — Darker corners: ambient occlusion

- Status: Implemented 2026-12-24 (approved by the developer 2026-12-23 with the proposed defaults; the result is not
  reviewed by the developer yet)
- Phase: 10
- Module / package: `ember.render`
- Depends on: S3-06, F3-014, F3-154
- Tasks: I3-1640

## Goal
Things stand on the ground instead of floating before it: corners, folds and gaps get less light from around.

## Scope
- **A first pass for depth and normals** of all opaque things on `SEMIREALISTIC`. The world pass then draws each pixel
  once only, contact shadows (F3-155) and depth of field (F3-158) read the same depth.
- **Contact shadows** (moved here from F3-155, as they need this pass): a short search in the depth picture for the last
  20 cm, which maps miss; `Lighting.contactShadows = 0.2f` in metres, 0 is off.
- **Occlusion** from depth and normals (GTAO) at half size, smoothed without crossing edges, brought up to full size.
- **It darkens only light from around** (F3-154's soft light and reflections), never the sun or a lamp.
- **Occlusion textures** of materials are combined with it: the darker one counts.
- Environment files: `"occlusion": { "radius": 0.6, "strength": 1 }`; the editor shows the term alone on request;
  `guide/editor/environment.md`.

## Non-goals
Bounced light in screen space, baked occlusion per vertex, use on phones.

## API sketch
```java
@PublicApi public final class Occlusion {                // renderer.occlusion()
    public boolean enabled = true;
    public float radius = 0.6f;                          // metres
    public float strength = 1f;                          // 0 to 1
}
```

## Performance
First pass at most 0.6 ms GPU, occlusion at most 0.7 ms, both at 2560 x 1440. The first pass has to earn part of that
back in the world pass; if it does not, it draws only what is near.

## Fallback
`LOW_POLY`: nothing of it exists, not even the pass.

## Acceptance criteria
1. In a corner of two walls and under a table the term falls to a set range; on an open plane it is 1 within 1%.
2. No light halo around a person before a far wall.
3. Turning the camera makes no flicker and no pattern that stands still on the screen.
4. Skinned, instanced and cut-out models, terrain and grass are in the first pass at the very same depth, without
   fighting for pixels.
5. A wall in full sun is as bright with it as without it.

## Tests
Picture tests with fixed scenes (1, 2, 4, 5), a difference of pictures along a camera run (3).

## Risks and questions
- Custom vertex shaders have to move the first pass as well. The assembler (F3-011) already makes a depth variant for
  shadows; the same is used.
- **Proposed default:** outlines and toon materials take part but can say `"occlusion": false`.

## Implementation notes (I3-1640, 2026-12-24)
**How it works**
- `FirstPass` draws depth and direction of everything solid with each shader's own vertex and fragment stage, under the
  define `emberFirstPassFlag`; `ember_writeColor` then writes the direction. `invariant gl_Position` in both variants
  gives the same depth. A shader of a game takes part without a change if it ends with `ember_writeColor`.
- `OcclusionDraw` hands the depths to the picture of the scene, finds the occlusion at half size (GTAO, 1 plane on
  *Medium*, 2 on *High*), takes the pattern of 4 x 4 points out along the surface only, and writes occlusion and contact
  shadow at full size into one texture. Materials read it in `ember/occlusion.glsl`.
- Instanced meshes and grass have a copy of their own for this pass, as for shadows: libGDX leaves the state of one
  shader behind in the mesh. That is a second copy in graphics memory.

**Deviations**
1. **Outlines are not in the first pass.** They take no light from around anyway.
2. No occlusion, and no contact shadow, on: transparent things, shaders that read the scene depth or do not end with
   `ember_writeColor`, what the see-through window opens, and what is drawn right before the camera (near layer).
3. The rise of a thing above the surface counts from about 1 to 6 degrees on only. Below that it was the rounding of
   points on flat ground, which lost 10% of its light near the horizon.
4. Added: `GraphicsSettings.occlusion` (0 on *Low*, then not even the pass; 1; 2), `RenderLook.OCCLUSION`,
   `Material.setOcclusion`, `runOcclusionChecks`.
5. Views without light, `WIRE` and pictures of probes have none.

**Checked** (`gradlew :demos:demo-shaders:desktop:runOcclusionChecks`, all 16 passed)
| Criterion | Result |
|---|---|
| 1 | Open ground 1.000 everywhere, to the horizon and from above. Corner of two walls 0.55 (range 0.40 to 0.62; worked out 0.5). Under the edge of a table 0.4 m high, with a radius of 1.5 m: 0.61 (limit 0.75) |
| 2 | Somebody 4 m before a wall: 0.000 off on the wall |
| 3 | 60 frames of turning, 400 places on ground and wall: 0.02 of 255 on the mean from frame to frame, 6 at most (limit 8, set after measuring), 8 in all |
| 4 | Skinned, instanced, cut-out, toon, terrain and grass, with the first pass but nothing darker: 0, 1 and 0 of 921,600 points differ in three views |
| 5 | Lit by the sun alone: 15 points differ, all where a box touches the ground and both have the same depth (20 allowed) |
| Contact shadows | A stick 3 cm above the ground has a shadow that a coarse map misses; ground and wall do not shade themselves |

`OcclusionTest` checks file, levels and standard values. The nine pictures of `demo-shaders` on `LOW_POLY` are the same
files, byte by byte. The checks for lights, shadows, HDR and surroundings and the editor's part `environment` passed.

**Time** (RTX 4070, 2560 x 1440, the temple of S3-06, median of three rounds each)
| What | Graphics card | Budget |
|---|---|---|
| Without | 4.5 to 4.9 ms | |
| First pass and contact shadows | + 0.3 to 0.5 ms | 0.6 ms |
| First pass and occlusion | + 0.3 to 1.1 ms | 1.3 ms |
| All | + 0.8 to 1.2 ms | 1.3 ms |

The processor needs 0.1 to 0.3 ms more a frame.

**Open**
- What the picture does not show cannot make anything darker: with the standard radius of 0.6 m the ground under a table
  gets hardly any, seen from above. This is how all methods of this kind behave.
- Rounds of the time differ by 0.4 ms, so the parts are known only roughly. Not timed: grass over a large terrain.
- Criterion 3 was measured on frames, not judged on a film by a person.
- Not tried on AMD, Intel or a phone.
- Not reviewed by the developer yet, nor are the guide pages.
- Full build with the Android apps and the check for old Android versions: 3,376 tests, 1 failed under load, a time limit
  in `demo-tiles` (`HouseTest`, the navmesh after a wall is taken away); that module's tests passed alone afterwards.
