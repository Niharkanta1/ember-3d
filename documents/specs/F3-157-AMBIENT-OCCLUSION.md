# F3-157 — Darker corners: ambient occlusion

- Status: Ready for review; written 2026-12-23, not reviewed by the developer yet
- Phase: 10
- Module / package: `ember.render`
- Depends on: S3-06, F3-014, F3-154
- Tasks: I3-1640

## Goal
Things stand on the ground instead of floating before it: corners, folds and gaps get less light from around.

## Scope
- **A first pass for depth and normals** of all opaque things on `SEMIREALISTIC`. The world pass then draws each pixel
  once only, contact shadows (F3-155) and depth of field (F3-158) read the same depth.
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
