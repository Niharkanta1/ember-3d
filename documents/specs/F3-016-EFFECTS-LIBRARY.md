# F3-016 — Effects library: water, dissolve, hit flash, scrolling UV, rim and hologram

- Status: Implemented 2026-12-04 (approved under the developer's standing approval of 2026-12-04; Q1-Q4 as
  proposed); checked on desktop and the phone
- Phase: 1
- Module / package: `ember-core` (`ember.render`, `ember.assets`), `kits/kit-gameplay` (`kit.common`, the hit flash
  link)
- Depends on: F3-011 (shader files, materials, `MaterialParams`), F3-013 (lights, fog), F3-014 (the scene target and
  its depth texture), F3-008 (`HitFlash`), ADR3-011 section 5 (the effects library)
- Tasks: I3-160

## Goal
A game gets the common stylised effects without writing GLSL: water with shore foam and a depth fade, a dissolve, a
hit flash on any model, scrolling textures for lava and conveyors, a fresnel rim and a hologram. Each is a built-in
shader used like `ember.toon` (a material names it), except the hit flash, which works on every model whatever its
shader. Game shaders get the same building blocks: the scene depth behind a transparent surface and the flash.

## Scope
- **Five built-in material shaders** (files in `ember/shaders/`, listed in `MaterialLibrary.BUILT_IN`, both tiers,
  fallback `ember.unlit`):
  - `ember.water`: procedural waves (two layers of gradient noise scrolling in different directions) bend the normal;
    colour from shallow to deep by the water's thickness over the scene behind it (the depth fade); a foam line where
    the water meets geometry (shores, rocks, legs) and foam on wave crests; cartoon (stepped) or smooth light; a rim
    at grazing angles; opacity rising with thickness and at grazing angles. Feature `sceneDepth`.
  - `ember.dissolve`: the model's PBR or cartoon shading (`toon` 0 or 1, like `ember.emissive`), with fragments whose
    noise value is below `amount` discarded and a glowing edge of `edgeWidth` in `edgeColor` × `edgeStrength`. Noise
    in the model's own space, so the pattern moves with the model.
  - `ember.scroll`: the glTF material's textures (base colour, emission, normal map) scroll by `speed` UV units per
    second; `emissionStrength` adds the base colour as light of its own (lava); `toon` as above.
  - `ember.rim`: PBR or cartoon shading plus a fresnel rim (`rimColor`, `rimPower`, `rimStrength`), for highlights,
    shields and "selected" looks.
  - `ember.hologram`: unlit; colour from a fresnel rim, horizontal scan lines moving up in world space and a flicker;
    `alpha` sets the opacity (used with additive or alpha blending).
- **Scene depth for materials** (shader feature `sceneDepth`):
  - the fragment header adds `uniform sampler2D u_sceneDepth;` and `#define EMBER_SCENE_DEPTH`; the chunk
    `ember/scene_depth.glsl` gives `ember_sceneDistanceBehind()` (the distance of the scene drawn so far at this
    pixel) and `ember_thickness()` (that minus this fragment's distance);
  - the world pass copies the scene target's depth (one `glBlitFramebuffer`) just before the first draw with such a
    shader, so the copy holds every opaque model; transparent materials are drawn after opaque ones;
  - a frame with such a model draws into the scene target even with no post effect on (decided from the previous
    frame: the first frame a water model appears it reads "far"), and the scene target is copied to the window at
    the end, as when every post effect failed (F3-014);
  - without a depth texture (a driver that rejected it, F3-014) or a scene target, `u_sceneDepth` reads 1 (far):
    water shows its deep colour and no shore foam.
- **Hit flash on every model:**
  - `Model.flash` (a colour; alpha is the strength, default 0): every shader that writes its colour through
    `ember_writeColor` (all built-ins and game shaders using the chunk) mixes the lit colour towards `flash.rgb` by
    `flash.a`, before fog;
  - engine uniform `u_modelFlash`, set per draw from the entity's `Model`;
  - the outline pass does not flash;
  - `kit.common.HitFlashSystem` (F3-008) writes `Model.flash` (colour of `HitFlash.color`, strength
    `HitFlash.strength`) on entities that have a `Model`.
- **Demo (`demo-shaders`):** the sea uses `ember.water` over a seabed with rocks, so the shore line and depth show;
  the demo's own water shader moves to a pond among the columns; four effect props on the island's corners
  (dissolving crate, lava rock, rim pawn, hologram pawn); the inner ring of props flashes through `Model.flash`.
  The full showcase is F3-017.

## Non-goals
- Water reflection and refraction (ADR3-011: semirealistic tier; Phase 3), vertex waves, normal-map textures for
  water (a game copies `water.frag`), caustics.
- Dissolve in the shadow and outline passes (the shadow and the hull stay whole; documented).
- Shader-level default render state (a water material still sets `blend` and `depthWrite`, Q1).
- A scene colour copy for refraction (the copy target has a colour buffer, unused; Q3).

## User-facing behaviour
- A material file `{ "shader": "ember.water", "blend": "alpha", "depthWrite": false }` on a plane gives animated
  water with foam where it meets the ground and objects, darker where it is deeper.
- `model.flash.set(1f, 1f, 1f, 1f)` turns a model white for as long as alpha stays 1; `flash.a = 0` ends it. With
  kit-gameplay, `HitFlash` on an entity flashes its model when it is damaged.
- `world.get(e, MaterialParams.class).set("amount", t)` on a dissolve material dissolves the entity's model.
- A game's shader declares `"features": ["sceneDepth"]` and calls `ember_thickness()` after
  `#include "ember/scene_depth.glsl"`.

## API sketch
```java
// ember.render.Model gains:
/** A colour the model is mixed towards after lighting; alpha is the strength (0 = off, 1 = all flash colour).
 * Used for hit flashes; set it every frame or once. Not saved by prefabs' defaults (starts transparent white). */
public final Color flash = new Color(1f, 1f, 1f, 0f);
```

Built-in shader parameters (set in materials or per entity with `MaterialParams`):

| Shader | Parameter | Type | Default | Meaning |
|---|---|---|---|---|
| `ember.water` | `shallow` | color | `#4fc8d8` | colour where the water is thin |
| | `deep` | color | `#14466e` | colour at `depthFade` metres and more |
| | `foam` | color | `#f4fbff` | foam colour |
| | `depthFade` | float | 2.5 | metres of water to reach `deep` and `opacity` |
| | `foamWidth` | float | 0.35 | metres of foam where the water meets geometry |
| | `crestFoam` | float | 0.86 | wave height (0-1) above which crests foam; 1 turns it off |
| | `waveScale` | float | 0.35 | waves per metre |
| | `waveSpeed` | float | 0.4 | how fast the waves move |
| | `waveStrength` | float | 0.6 | how much the waves bend the light |
| | `clarity` | float | 0.9 | opacity of deep water (thin water is clearer) |
| | `toon` | float | 1 | 1 stepped light, 0 smooth |
| `ember.dissolve` | `amount` | float | 0 | 0 whole, 1 gone |
| | `edgeColor` | color | `#ff8a2a` | colour of the burning edge |
| | `edgeWidth` | float | 0.06 | width of the edge in noise units |
| | `edgeStrength` | float | 3 | edge brightness (above 1 feeds glow) |
| | `noiseScale` | float | 3 | noise cells per metre of the model |
| | `toon` | float | 0 | 1 cartoon shading |
| `ember.scroll` | `texture` | texture | none (white) | the shader's own texture, multiplied with the base colour |
| | `speed` | vec2 | `[0, 0.25]` | UV units per second |
| | `textureScale` | float | 1 | metres per repeat when the mesh has no texture coordinates |
| | `emissionStrength` | float | 0 | the base colour added as light (lava) |
| | `toon` | float | 0 | 1 cartoon shading |
| `ember.rim` | `rimColor` | color | `#8fd8ff` | rim colour |
| | `rimPower` | float | 3 | higher: thinner rim |
| | `rimStrength` | float | 1.5 | rim brightness |
| | `toon` | float | 0 | 1 cartoon shading |
| `ember.hologram` | `color` | color | `#46e6ff` | hologram colour |
| | `lineDensity` | float | 14 | scan lines per metre (world height) |
| | `lineSpeed` | float | 1.2 | metres per second the lines move up |
| | `lineStrength` | float | 0.5 | how dark the gaps between lines are |
| | `rimPower` | float | 2 | fresnel exponent |
| | `flicker` | float | 0.15 | random brightness change, 0 off |
| | `alpha` | float | 0.7 | opacity |

(The water's opacity parameter is `clarity`; `opacity` is a gdx-gltf engine uniform.)

GLSL for game shaders:
```glsl
// "features": ["sceneDepth"] in the shader file
#include "ember/scene_depth.glsl"
float ember_sceneDistanceBehind();  // metres along the view direction to what was drawn before (opaque scene)
float ember_thickness();            // ember_sceneDistanceBehind() - this fragment's distance, >= 0
// every material shader: uniform vec4 u_modelFlash, applied inside ember_writeColor
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** a material file naming the shader; `model.flash.a = 1`; for kit users, `HitFlash` just works.
- **Names:** water, dissolve, scroll, rim, hologram (the common terms); `flash` on `Model` (the kit's `HitFlash`
  writes it); `sceneDepth` mirrors the post header's `u_depth` with a name that says whose depth it is.
- **Units:** metres for depths and widths of water; UV units per second for scrolling; colours linear 0-1.
- **Per-frame calls:** none needed; setting `flash` or `MaterialParams` values does not allocate.
- **Cost:** `ember.water` costs the scene target (a full-screen copy at the end if no post effect is on) and one
  depth blit per frame, plus a second depth target the size of the window. Documented in `Model`/the guide.
- **Internal state:** the depth copy target, the previous-frame decision and `u_modelFlash` stay internal.
- **Misuse:** a `sceneDepth` shader on an opaque material is drawn among opaque models and reads a depth copy made
  at its first draw; dev runs log "Material 'material.sea' uses shader 'ember.water', which reads the scene depth:
  make it transparent (blend alpha, depthWrite false), or it sees only part of the scene" once.

## Data model
- `Model.flash` in prefab JSON: `"Model": { "asset": "model.crate", "flash": "#ffffff00" }` (the `color` kind).
- Shader file feature `sceneDepth` (with `FEATURES`); not combinable with `post`.
- Engine uniforms (reserved names): `modelFlash`, `sceneDepth`.
- Built-in files: `water`, `dissolve`, `scroll`, `rim`, `hologram` (`.shader.json` + `.frag`), `dissolve.vert`,
  `scene_depth.glsl`.

## Dependencies
- libGDX `GL30.glBlitFramebuffer` (GL 3.3 / ES 3.0, which Ember3D requires), `FrameBuffer`.
- No new library.

## Lifecycle/resource ownership
- The post chain owns the depth copy target in its `RenderTargets` (created on first use, disposed after 120 unused
  frames, managed by libGDX for context loss).
- The world pass reports whether the frame drew a `sceneDepth` model; the renderer passes that to the next frame's
  `PostChain.begin`.

## Error handling
- Built-in shaders that fail to compile behave as any built-in (error shader in dev runs, `ember.unlit` in release).
- Opaque `sceneDepth` material: the dev-run warning above; release builds draw it.
- No depth texture: `u_sceneDepth` reads far, as above (logged once by F3-014's target code already).

## Performance considerations
- Water: one depth blit per frame (a GPU copy of the depth buffer) and, without post effects, one colour blit to
  the window; ~10 noise evaluations per water fragment. Phone budget measured in the demo (60 fps target).
- Hit flash: one `vec4` uniform per draw, a `mix` per fragment.
- Dissolve: two-octave value noise per fragment; discard turns off early depth on some GPUs for that model only.
- No allocation per frame (flags and the copy are fields; the flash colour is read in place).

## Worked example
```java
// assets/materials/sea.material.json:
// { "version": 1, "shader": "ember.water", "blend": "alpha", "depthWrite": false, "queue": 1,
//   "params": { "deep": "#0d3a5c", "foamWidth": 0.5 } }
int sea = world.create();
world.add(sea, new Transform());
world.add(sea, new Model("model.plane")).material = "material.sea";

// A dissolving enemy: material.enemy_dissolve uses ember.dissolve
MaterialParams params = world.add(enemy, new MaterialParams());
params.set("amount", 0.5f);

// A hit flash without the kit
Model model = world.get(enemy, Model.class);
model.flash.a = flashLeft > 0f ? 1f : 0f;
```

## Acceptance criteria
1. Every new built-in shader passes the portability tests (`BuiltInShadersTest`: assembly, reserved words, varyings).
2. `ember.water` in the demo shows foam along the island's shore and around rocks, and gets darker and more opaque
   with depth, on desktop and the phone, with and without post effects.
3. A dissolving model shows a glowing edge and holes; a scrolling rock scrolls; the rim and hologram look as
   described.
4. `Model.flash` turns any model (PBR, toon, emissive, unlit, game shader) towards the flash colour; `HitFlash` writes
   it (tested headless).
5. No allocation per frame added; phone at 60 fps in the demo.

## Tests
- `BuiltInShadersTest` covers the five new shaders through `BUILT_IN` (dynamic tests).
- `ShaderFilesTest`: `sceneDepth` is a feature; with `post` it is refused.
- `GlslAssembler`/`BuiltInShadersTest`: the `sceneDepth` header declares `u_sceneDepth`; `u_modelFlash` is in every
  material header and the engine uniform list.
- Messages listing the built-in shaders updated.
- `CommonKitTest`: `HitFlashSystem` writes `Model.flash` on damage and clears it after `seconds`.
- Schema/prefab tests: `Model.flash` is a colour field.
- `ShadersDemoTest`: the demo's materials and models load.
- Manual: desktop and phone screenshots, frame rate, resume.

## Implementation notes
- **Engine side:** `ShaderFiles` gains the feature `sceneDepth` and the engine uniforms `modelFlash` and `sceneDepth`;
  `GlslAssembler.header` declares `u_modelFlash` in every material fragment stage and, for `sceneDepth` shaders,
  `u_sceneDepth` with `EMBER_SCENE_DEPTH`. `ember_writeColor` mixes in the flash before gamma and fog.
  `EmberShader` sets `u_modelFlash` per draw from the part's `EmberMaterialAttribute.flash` (the entity's
  `Model.flash`, set in `WorldPass.parts`) and binds the scene depth per draw. `WorldPass` marks models whose shader
  reads the scene depth (`drewSceneDepth()`); `GdxRenderer.beginFrame` passes it to `PostChain.begin`, and
  `PostChain.sceneDepth()` blits the scene target's depth into `RenderTargets.depthCopy` at the first call of a frame.
- **Depth read in place (added after the phone measurement):** on the phone the mid-frame blit cost about 1.5 ms
  (a tiled GPU stores and reloads the whole frame around it). Where `GL_ARM_shader_framebuffer_fetch_depth_stencil`
  exists (the Adreno 620; most Mali and Adreno GPUs), `MaterialLibrary.depthFetch` adds the extension and
  `EMBER_DEPTH_FETCH` to `sceneDepth` shaders, `ember/scene_depth.glsl` reads `gl_LastFragDepthARM`, no copy is
  made and no scene target is forced. Desktop GPUs take the copy path (logged at start: "Scene depth for materials:
  copied before transparent draws").
- **Shaders:** `water` (value noise in two layers, normal from screen-space derivatives of one height, light from
  ambient and directional lights only), `dissolve` (+ `dissolve.vert`, which defines `EMBER_LOCAL_POSITION` for
  `standard.vert`'s new `v_localPosition`; 3D value noise `ember_valueNoise3` in `noise.glsl`), `scroll`
  (`ember_projectedUV` in `uv.glsl`), `rim`, `hologram`; chunk `scene_depth.glsl`.
- **Kit:** `HitFlashSystem` writes `Model.flash` (colour of `HitFlash.color`, alpha = strength) on hit and at the end.
- **Demo:** the sea is `material.sea` (`ember.water`) over a shallow shelf and a seabed with 12 rocks; the custom
  water fills a pond among the columns; `material.dissolve`, `material.lava` (with `texture.lava`, made by
  `make_lava.py`), `material.rim` and `material.hologram` on four props on the island's diagonals; the inner ring
  flashes red through `Model.flash`.
- **Checked (2026-12-04), desktop** (RTX 4070, 1280×720): every effect draws; shore foam, foam round the rocks and
  the shelf's lighter water show the depth fade, also in the preset without post effects (forced scene target,
  `F3-016-desktop-no-post.png`); 180 fps (vsync), render calls 121 (`F3-016-desktop.png`).
- **Checked (2026-12-04), phone** (Adreno 620, 2340×1080): all five shaders compile from the same GLSL; depth read
  in place. Frame rates by preset: pixelate 59-60 (56 after the averaging fix), scanlines 59, no effects 57-59,
  fade 53, edges 52, default (glow, grade, vignette) 53 (`F3-016-phone.png`, `F3-016-phone-no-post.png`). The same
  scene with the sea on `ember.unlit`: 60, 60, 60, 59, 56, 60. After home and relaunch everything draws again
  (`F3-016-phone-resumed.png`, 57 fps).
- **Measurements on the phone that shaped the water shader:** first version 47-48 fps in every preset; without the
  depth blit 52-53; with sun-only light (no shadow-map PCF, point or spot lights over half the screen) +1.5 ms; with
  the depth read in place 57-58 without glow. Removing one noise layer gained under 1 fps, so it stays.
- **Tests:** `BuiltInShadersTest` covers the five shaders (portability and varyings, 10 dynamic tests) and
  `sceneDepthShadersGetTheDepthAndEveryMaterialStageGetsTheModelFlash`; `CommonKit3dTest
  .theHitFlashShowsOnTheEntitysModel`; message and schema expectations updated (`ShaderFilesTest`, `MaterialTest`,
  `MaterialLibraryTest`, `ComponentSchemaTest`).
- **Deviations:**
  - `ember.scroll` has its own `texture` and `textureScale` parameters and projects from world space when a mesh has
    no texture coordinates (the demo models have none);
  - the water is lit by ambient and directional light only (phone cost), and its normal comes from screen-space
    derivatives (2×2-pixel steps, invisible at cartoon look);
  - the depth read in place (`GL_ARM_shader_framebuffer_fetch_depth_stencil`) was added for the phone budget;
  - `crestFoam` defaults to 0.86, not 0.32 (the spec's value foamed most of the surface);
  - acceptance 5 is not met in the glow presets: 52-53 fps on the phone with the sea over half the screen (about
    2.5 ms over the unlit sea); 57-60 without glow.
- **Not checked:** the API 23 emulator; a GPU without the depth fetch extension on Android (copy path runs on
  desktop only); hot reload of the new shaders; a skinned model with `ember.dissolve`.

## Risks/open questions
- **Q1 — render state in shader files:** keep render state in materials (a water material sets alpha and no depth
  write)? Proposed: yes; shader-level defaults when more effects need them.
- **Q2 — the previous frame decides the scene target:** one frame of "far" depth when water first appears. Proposed:
  accept; a pre-scan of the world would cost a second walk over the models each frame.
- **Q3 — depth copy target with a colour buffer:** libGDX frame buffers attach their first texture as colour, so a
  depth-only buffer needs raw GL and its own context-loss handling. Proposed: use the scene target's layout (colour +
  depth, ~2× the window in memory) now; the colour buffer serves refraction later.
- **Q4 — the flash in `Model` rather than a component:** one field on the model is what F3-008 planned and costs
  nothing when unused. Proposed: yes.
- Risk: discard-based dissolve leaves the shadow and outline whole; acceptable for short dissolves.
- Risk: water plus glow over half of a 2340×1080 screen misses 60 fps on the Adreno 620 by about 2.5 ms. Options
  for later: glow at a lower resolution on phones, a cheaper water variant for `LOW_POLY`, or a render scale.
