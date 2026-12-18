# F3-077 — Render fixes: grey textures, blend while playing

- Status: Implemented 2026-12-18 (I3-835)
- Phase: 5b
- Module / package: `ember-core` (`ember.assets.internal`, `ember.render`, `render.internal`)
- Depends on: F3-011 (shaders and materials), F3-018 (instancing)
- Tasks: I3-835

## Goal
Fix two faults S3-11 found, which silently gave the wrong picture with no error:
1. **A grey PNG used as a material's texture reads as black.** libGDX loads an 8-bit grey PNG as an alpha-only
   texture; a shader that reads its red channel gets 0. The see-through window's mask never opened.
2. **`Material.setBlend` while playing does not reach instanced models.** The smooth window showed only its cut centre
   until the blend was written into the material's file.

## Scope
- **Grey textures:** every texture the engine loads for a material is uploaded so that a shader reads the grey value
  in red, green and blue and 1 in alpha, whatever the PNG's colour type (grey, grey with alpha, palette, RGB, RGBA).
  - Grey with alpha keeps its alpha.
  - Done where the engine turns the file into a texture (`GdxAssets`), by converting the `Pixmap` to RGB(A) before the
    upload when its format is `Alpha` or `LuminanceAlpha`; at most one conversion per texture, at load.
  - Fonts and the UI's atlases are not touched (they are not material textures).
- **Blend, cull, depth and queue while playing:** a change to a material's state (`setBlend`, `setCull`,
  `setDepthTest`, `setDepthWrite`, `setQueue`) takes effect from the next frame for every model that uses the material:
  plain, instanced and skinned. The world pass already counts `stateVersion`; instanced batches must look at it when
  they are grouped and sorted.
- A **warning in dev mode** when a material's texture parameter names a texture that has only an alpha channel after
  loading (should not happen after the fix; kept as a guard for formats libGDX adds later).

## Non-goals
- Texture compression, mipmap settings, sRGB handling.
- Changing a material's shader while playing (already a new material).

## User-facing behaviour
A grey mask, noise or height picture looks in a shader as it looks in an image viewer. Switching a material to
blended or back while the game runs shows at once on every model that uses it.

## API sketch
No new public API. Javadoc of `Material.setBlend` and the other state setters gains one sentence: *"Takes effect
from the next frame for every model that uses this material, instanced ones too."* Javadoc of `Assets` texture loading
states that grey PNGs are read as grey in RGB.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** nothing to call; textures and materials behave as their names say.
- **Names:** unchanged.
- **Units and conventions:** unchanged.
- **Per-frame calls:** the world pass compares an `int` per instanced batch each frame; no allocation.
- **Cost:** conversion of a grey picture at load: linear in its pixels, once.
- **Internal state:** none handed out.
- **Misuse:** none new.

## Data model
None.

## Dependencies
libGDX `Pixmap` (core). No new dependency.

## Lifecycle/resource ownership
The converted `Pixmap` replaces the loaded one before upload and is disposed after it, as the loaded one is today.

## Error handling
A picture libGDX cannot load fails as today (the magenta fallback in dev mode, an error otherwise).

## Performance considerations
A 256 × 256 grey mask converts in well under 1 ms on the phone, once. The per-frame check is one comparison per batch.

## Worked example
`textures/window-leafy.png` saved as 8-bit grey, named as `windowMask` in a material: the window opens where the
picture is white (F3-081).

## Acceptance criteria
1. A 4 × 4 grey PNG with known values, used as a material texture, reads back (through a render to a target and
   `glReadPixels` in a headless GL test, or in a desktop screenshot test) with red = green = blue = the value and
   alpha = 1; grey with alpha keeps its alpha.
2. An instanced model whose material is switched from opaque to blended while playing is drawn blended in the next
   frame, and back again; the same for cull and queue.
3. demo-shaders' existing pictures do not change (its screenshot checks pass).

## Tests
`GreyTextureTest` (loader converts `Alpha` and `LuminanceAlpha` pixmaps; RGB and RGBA untouched), `WorldPassTest`
cases for a state change on an instanced batch (the batch is re-sorted into the blended queue). One desktop picture of
S3-11's mask on a quad, before and after.

## Risks/open questions
1. Some games might use an alpha-only picture on purpose (a font-like mask read from `.a`). After the fix such a
   picture reads 1 in alpha and its grey in RGB; a shader reading `.a` would break. No engine shader does; the task
   checks every `*.frag` in the repository and notes the rule in the shaders' guide.

## Implementation notes (I3-835, 2026-12-18)
**What is where**
- `ember.assets.internal`: `ColourTextures` — a `Parameter` that marks the manifest's textures, a `Loader` (libGDX's
  `TextureLoader`, registered for `Texture`) that reads a marked texture through `ColourData`, and `inColour`, which
  turns an `Alpha` picture into RGB888 and a `LuminanceAlpha` one into RGBA8888. `GdxAssets` queues every `texture`
  entry with the marker; atlas and font pages are loaded without it and are not touched.
- `render.internal.WorldPass`: `refreshState` applies a changed material state to a model's parts; instanced groups
  call it once a frame (they only re-resolved their parts when the material library changed). `MaterialLibrary` warns
  in dev mode, once per texture, when a texture parameter's texture still has only alpha.
- Javadoc: `Material`'s state setters and `Assets`. Guide chapter 01: the rule for grey pictures (section 9.2) and
  state changes while playing (section 4).

**Decided on the way**
- `ColourData` is a managed texture data that reads the file again and turns it again after a lost GL context
  (Android), so no copy of the pixels is kept. A colour picture goes the same way and is uploaded as it is.
- Only `texture` entries of the manifest are turned, which includes pictures used by the UI as regions; none of the
  repository's manifests has a grey or palette PNG, so no picture changes.
- No shader in the repository reads a texture's `.a` alone (risk 1): checked over every `*.frag`.
- For tests, `WorldPass` has `beginInstancedFrame` (the reset that `draw` did inline), `instancedMaterial`, and
  `addInstance` is package-private.

**Checked**
- `GreyTextureTest` (5): `Alpha` to RGB and `LuminanceAlpha` to RGBA with their values; colour pictures untouched;
  through `GdxAssets` the manifest's grey files become RGB and RGBA, a colour picture and an atlas page do not change;
  the file's 16 values reach the upload, also when read a second time.
- `MaterialSelectionTest`: an instanced model whose material goes from opaque to blended, cull none and queue 3 has it
  in the next frame, and goes back; this test fails without the fix.
- `ember-core` 962 tests pass.
- Desktop, read back from the GPU (a 4 × 4 grey PNG drawn into a target and read with `glReadPixels`): loaded by
  libGDX alone every pixel reads (0, 0, 0); through the engine's assets each reads red = green = blue = its value (0,
  16 … 240) and alpha 255; the grey PNG with alpha reads its grey and keeps its alpha (255 − 8 × index).

**Deviations**
- The picture of S3-11's mask before and after was replaced by the read-back above: the spike's masks had been saved
  as RGB to work round the fault, so they look the same before and after; the read-back shows the fault and the fix
  with numbers.
- The instanced state test is in `MaterialSelectionTest`, beside the test of the same change on plain models, not in
  `WorldPassTest`.
