# ADR3-015: Clustered forward lighting on the semirealistic tier

- Status: Accepted (developer, 2026-12-23)
- Date: 2026-12-23
- Amends: ADR3-001 (lights for each object), ADR3-004 (tiers). Evidence: `spikes/S3-06-SEMIREALISTIC-PIPELINE.md`

## Context
Each object gets a fixed number of light slots, 8 point and 4 spot lights on `SEMIREALISTIC`. In a hall with 68 lamps
the floor, one mesh, loses most of them. Phase 10 needs many lamps, ambient occlusion, transparent things, and shaders
that games write themselves (ADR3-011).

## Decision
- On `SEMIREALISTIC` the view is cut into 16 x 9 x 24 blocks. The CPU lists the lamps of each block into textures every
  frame, and the shared chunk `ember/lights.glsl` reads them.
- A first pass draws depth and normals. The world pass then draws each visible pixel once.
- `LOW_POLY`, and so every phone, keeps the slots.
- GL 3.3 stays the only thing asked for.

**Amended 2026-12-25 (I3-1730, F3-167),** after the measurement of spike S3-14 on the phone; the developer chose to build
all measured parts. `LOW_POLY` keeps the slots, unless a game asks for `RenderFeature.MANY_LIGHTS`. Then it uses the
same lists as `SEMIREALISTIC`, for at most 32 lamps, without the first pass. The spike's tiles of the floor are not
taken: the blocks of the view work for every camera, and there is one way to keep.

## Why
- Its picture is the same in every pixel as with every lamp tested, with 68 and with 256 lamps.
- 1.57 ms of GPU time with 68 lamps, 2.07 ms with 4x MSAA; deferred takes 1.64 ms without MSAA.
- Toon, terrain and the shaders of games stay as they are, if they use the chunk.

## Not taken
- **Slots as today:** wrong for large meshes.
- **Deferred:** no faster at 68 lamps and equal at 256. It would need a second, forward way for glass, new shaders for
  toon and games, and has no cheap MSAA.
- **Both side by side:** every shader twice.

## Consequences
- `ARCHITECTURE.md`, section Frame, is changed with F3-156 and F3-157.
- The CPU makes the lists: 0.15 ms for 68 lamps, 0.51 ms for 256.
- Shaders of games that loop over the light uniforms themselves see no lamps on this tier; F3-156 looks for them.
