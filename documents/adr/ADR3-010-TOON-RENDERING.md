# ADR3-010: Cartoon shading and outlines

- Status: Accepted (the developer, 2026-11-30)
- Amended by ADR3-011 (accepted by the developer, 2026-12-04): `TOON` becomes one shading model of the shader system, and
  screen-space edges become a post effect on both tiers.
- Date: 2026-11-30

## Context
The first game (ADR3-009) has a cartoon look: flat bands of light, clear silhouettes and outlines. It must run on
phones (OpenGL ES 3.0, `LOW_POLY` tier, ADR3-004) and on desktop. gdx-gltf (ADR3-001) renders PBR by default and
lets a game supply its own shaders through its shader provider.

## Decision
- **Shading model `TOON`** in `ember.render`, next to gdx-gltf's PBR:
  - diffuse light quantised into bands through a small ramp texture per material (2–3 bands by default);
  - an optional hard-edged highlight and a rim light;
  - one directional shadow map, sampled with a hard edge;
  - the base colour texture and vertex colours from glTF, so low-poly art can use flat colours.
- **Outlines by the inverted hull method** on every tier:
  - each outlined mesh is drawn a second time with front faces culled, its vertices pushed out along their normals
    in the vertex shader, in one solid colour;
  - the width is in screen-space pixels, so outlines stay even when the camera zooms;
  - skinned meshes run the same skinning in the outline shader.
- **Material data:** a material asset (the carried-over `material` asset type) or glTF `extras` select `TOON` and set
  the ramp, rim, outline width and outline colour. Unset values come from the scene's defaults.
- **Projectiles, decals and particles** are unlit and not outlined, to keep them cheap and readable.
- **Optional desktop pass, later:** screen-space edges from depth and normals as a post-processing step on the
  `SEMIREALISTIC` tier, marked desktop-only. Not part of the first game's needs.

## Alternatives
1. **Screen-space edge detection everywhere:** catches inner edges and needs no second draw, but needs a normal
   buffer and a full-screen pass that is costly on phones.
2. **gdx-gltf PBR with stylised textures:** no custom shaders, but no banded light and no outlines.
3. **Unlit flat colours with baked lighting:** cheapest, but no dynamic lights or shadows, and baking needs a tool
   chain.

## Consequences
- **Two draw calls per outlined mesh.** Budgets in spike S3-01 and in the Phase 1 spec count them.
- **Art rule:** inverted hulls need smooth normals at hard edges or the outline splits. The Blender export guide
  covers it; a separate outline-normal attribute is a later option if needed.
- **Shaders** compile on desktop GL 3.3 and OpenGL ES 3.0, pass the GLSL ES reserved-word test (`TEST_PLAN.md`) and
  are recreated after an Android context loss.

## Risks
- **gdx-gltf's shader hooks** may not expose everything needed (shadows, skinning) for a custom shader. Spike S3-01
  checks this first; the fallback is a custom shader provider that reuses gdx-gltf's shader chunks.

## Impacted specifications
Phase 1 rendering specs (`IMPLEMENTATION_PLAN.md`), spike S3-01, the Blender export guide.
