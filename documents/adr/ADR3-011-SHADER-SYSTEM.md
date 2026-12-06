# ADR3-011: A shader and material system for any game shader

- Status: Accepted (the developer, 2026-12-04), from the developer's requirement of 2026-12-04
- Date: 2026-12-04

## Context
- **The requirement** (the developer, 2026-12-04): Ember3D needs a proper shader system, not one-off patches. It must
  run any shader a game needs: cartoon, pixel-art (pixelation), water, emission, glow, and custom shaders a game
  writes itself.
- **Spike S3-01** showed that gdx-gltf 2.3.0 can host a cartoon look by patching its PBR shader source. That works,
  but each effect patches text anchors in gdx-gltf's GLSL, so it does not scale to many shaders or to game-written
  ones.
- **The spike's outlines** (inverted hulls, ADR3-010) draw only silhouettes, and they split at hard edges. Some looks
  need inner edges too, which only a screen-space pass gives.
- **Platforms (ADR3-004):** desktop runs OpenGL 3.3 core, Android OpenGL ES 3.0. The developer's phone
  (Adreno 620) held 60 fps with the spike's scene, but its headroom under vsync is not measured.

## Decision
A **shader and material system in `ember.render`**. gdx-gltf stays the model loader and scene graph (ADR3-001), and
its shader code is reused as chunks. gdx-gltf and libGDX shader types stay hidden behind Ember3D's own API.

### 1. Shaders are assets
- **A shader asset** is a JSON file in the manifest. It names a vertex and a fragment GLSL file, declares its
  parameters (name, type, default) and its features (lit, skinned, instanced, shadowed, transparent), and states its
  tier support.
- **GLSL is written once** for both platforms. The system adds the version line (`#version 330` on desktop,
  `#version 300 es` on Android) and the compatibility defines.
- **A chunk library** of shared GLSL, pulled in with `#include "ember/<chunk>.glsl"`:
  - skinning, instancing, morph targets;
  - lights (directional, point, spot), the shadow map, fog;
  - PBR, cartoon bands, rim light, normal mapping;
  - common helpers (noise, UV scrolling, screen position, depth).

  The chunks start as gdx-gltf's own shader code, vendored and split up under its Apache 2.0 licence. A custom
  shader that includes them gets skinning, shadows and lights without rewriting them.
- **Variants** are made from defines (skinned or not, number of lights, shadows on or off), compiled on demand and
  cached. A scene can compile its variants ahead of the first frame.

### 2. Materials
- **A material** is a shader plus parameter values: numbers, vectors, colours, textures, and built-ins like time,
  camera and screen size. It comes from a material asset (the carried-over `material` type), from glTF `extras`,
  or from Java.
- **Per-entity overrides** (a hit flash colour, a dissolve amount) go through a component, without copying the
  material.
- **Render state** per material: blending (opaque, alpha, additive), culling, depth test and write, render queue.

### 3. Built-in shading models
These are shader assets like a game's own:
- `PBR`, gdx-gltf's lighting;
- `TOON` (ADR3-010): ramp-texture bands, hard highlight, rim light, stepped shadows;
- `UNLIT`;
- `EMISSIVE`: emission colour and texture, which feeds glow.

### 4. Passes and post-processing
- **A frame graph** of named passes replaces the fixed order in `ARCHITECTURE.md` ("Frame"):
  - the shadow pass, the world pass and the outline pass;
  - optional depth and normal pre-passes, made only when an effect asks for them;
  - post effects;
  - the UI.
- **Render targets** (colour, depth, normals) are created on demand and recreated after a context loss.
- **Post effects** are shader assets too, chained in an order the game sets:
  - **glow:** bloom from emissive and bright pixels;
  - **pixelation:** a low-resolution target with nearest-neighbour upscale, optionally with palette quantisation;
  - **screen-space edges:** from depth and normals, for the inner edges that inverted hulls miss;
  - **colour grading:** a lookup texture;
  - **vignette** and **fade**;
  - a game's own effects.

### 5. An effects library in `ember.render`
Ready-made shaders, each one material or post effect:
- **water:** scrolling normals, a depth fade at shores and simple foam on all tiers; reflection and refraction on the
  semirealistic tier;
- **dissolve**, **hit flash**, **scrolling UV** (lava, conveyors), **fresnel/rim**, **hologram**;
- **outline normals:** inverted hulls use normals averaged per position, computed at load time or read from a second
  attribute that the Blender add-on bakes. This closes the gaps at hard edges.

### 6. Development and robustness
- **Hot reload:** in dev runs, editing a GLSL or shader file recompiles it in place.
- **Errors:** a compile error logs the file and line. In dev runs the material shows a bright error shader. In
  release builds it falls back to `UNLIT`.
- **A shader panel** in the dev tools lists the shaders and variants, shows the parameters live, and switches post
  effects on and off.
- **Context loss:** shaders, variants and targets are recreated on Android after a GL context loss.
- **Tests:** every shader asset compiles headlessly through a GLSL ES 3.0 check where available, plus the reserved-word
  test (`TEST_PLAN.md`), and a demo shows each built-in on desktop and Android.

### 7. Tiers
- Each shader and post effect states its tier (`LOW_POLY`, `SEMIREALISTIC`) and its fallback.
- Effects that need extra passes (edges, glow, water depth fade) have a phone budget measured on the API 23 emulator
  and on the developer's phone.

### Amendment to ADR3-010
- `TOON` becomes one shading model of this system.
- Inverted hulls stay the default outline on all tiers, with averaged outline normals.
- Screen-space edges are available on both tiers as a post effect, no longer desktop-only, behind a measured phone
  budget.

## Alternatives
1. **Keep patching gdx-gltf's shaders per effect (the spike's way):** quick for one look, but brittle against
   gdx-gltf updates. Games cannot add their own shaders without the same patching.
2. **Write a renderer of our own and drop gdx-gltf's rendering:** full control, but it repeats PBR, skinning and
   shadows that gdx-gltf already has, and delays Phase 1.
3. **A node-based shader graph now:** friendly for artists, but it needs an editor. It is a candidate for the
   in-game editor (Phase 11), generating the same shader assets.

## Consequences
- **Phase 1 grows:** the shader system, materials, built-in shading models, the frame graph and the first post
  effects (glow, pixelation, edges) come before the rest of the Phase 1 rendering work. The roadmap's Phase 1 adds a
  shader demo (`demo-shaders`) to its exit gate.
- **gdx-gltf's GLSL is vendored** (Apache 2.0, attribution in the chunks and `ART-CREDITS`/notices) and has to be
  merged by hand when gdx-gltf is upgraded. The Java side stays a dependency.
- **The public API grows** in `ember.render`: `Shader`, `Material`, `MaterialOverride`, `PostEffect`, `RenderPass`.
  Each comes with a spec and an API sketch before any code.
- **No new library:** the system uses libGDX and gdx-gltf only.

## Risks
- **Phone cost of extra passes:** the depth and normal pre-passes and the full-screen effects cost fill rate.
  Budgets are measured per effect, and effects stay opt-in.
- **GLSL portability:** drivers differ (Adreno, Mali, PowerVR), and desktop core profiles reject old syntax. Shaders
  are compiled on both platforms in the demo, and the developer checks real phones.
- **Vendoring gdx-gltf's shaders** brings maintenance work on upgrades.
- **Scope:** the effects library can grow without end. Phase 1 delivers the system plus the effects listed above;
  further effects come when a game or demo needs them.

## Impacted specifications
- ADR3-010 (the amendment above), `ARCHITECTURE.md` (`ember.render`, "Frame"), `ROADMAP.md` (Phase 1),
  `IMPLEMENTATION_PLAN.md` (Phase 1 tasks), `TEST_PLAN.md` (shader tests).
- New Phase 1 specs F3-010 onwards.
