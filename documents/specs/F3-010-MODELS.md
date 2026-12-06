# F3-010 — glTF models and the world pass

- Status: Implemented (I3-100, 2026-12-04); approved by the developer 2026-12-04 with Q1 and Q2 as proposed
- Phase: 1
- Module / package: `ember-core` (`ember.render`, `ember.assets`, `ember.data`); `tools/asset-tools`; the module check
- Depends on: F3-001 (Transform), F3-003 (data layer), F3-004 (`Renderer`), F3-007 (asset tool), S3-01 (finding),
  ADR3-001, ADR3-011
- Tasks: I3-100

## Goal
A game shows a glTF model by giving an entity a `Transform` and a `Model` that names a manifest asset. The engine
loads the file through gdx-gltf and draws every such entity in the world pass, on desktop and Android. This is the
base that the shader system (I3-110, F3-011) and the rest of Phase 1 build on.

## Scope
- **Dependency:** gdx-gltf 2.3.0 enters `ember-core` as an `implementation` dependency. Its types stay in `internal`
  packages, enforced by an architecture rule.
- **Manifest type `model`:**
  - for `.gltf` (with its buffers and images) and `.glb` files, loaded by gdx-gltf through the asset manager, one
    `GLTFLoader` per file (S3-01, surprise 1);
  - the asset tool writes `model` entries for these files (the type name reserved in F3-007);
  - hot reload in dev runs: a changed model file is reloaded, and entities showing it pick up the new one.
- **The `Model` component** (`ember.render`), registered by the engine like `Transform`, so prefabs can use it:
  - the model asset's ID;
  - visible or hidden.
- **The world pass** in the engine's renderer, between `beginFrame()` and `endFrame()`:
  - every entity with `Transform` and `Model` in the current scene's world is drawn with its interpolated world
    matrix (F3-001);
  - one gdx-gltf model instance per entity, created on first draw and released when the component or entity goes;
  - nodes and materials as the glTF file has them; skinned models in their bind pose (animation is Phase 2).
- **Shaders for this task:** gdx-gltf's PBR shaders with the GLSL version set per platform (`#version 330` on
  desktop, `#version 300 es` on Android; S3-01, surprise 2). I3-110 replaces this with the shader system.
- **Placeholder lighting until I3-130:** a fixed ambient light and one directional light, so models are not black.
  I3-130 replaces it with light components. No shadows yet.
- **`renderCallsLastFrame()`** reports the world pass's draw calls.
- **Context loss (Android):** models and shaders work after the app is paused and resumed.

## Non-goals
- The shader system, custom shaders, materials in data, cartoon shading and outlines (I3-110 to I3-160).
- Light components, shadows and fog (I3-130); post effects (I3-140).
- Animation playback (Phase 2), level loading from glTF nodes (I3-210), picking (I3-200), instancing and LOD
  (I3-180, Phase 9), culling beyond what gdx-gltf does (none in this task).
- Several cameras or viewports; the world camera only.
- Public access to gdx-gltf or libGDX `g3d` types.

## User-facing behaviour
- A game lists a model in the manifest, or lets `assetTool` write the entry, puts it in a loaded group, and adds
  `Model` to an entity. The model appears at the entity's position, rotation and scale, and moves with it, smoothly
  between fixed steps.
- Hiding a model (`visible = false`) or removing the component stops drawing it. Destroying the entity frees its
  instance. The asset itself stays loaded until its group is unloaded.
- In a dev run, saving a changed `.gltf` file reloads it, and every entity showing it shows the new version.
- The debug overlay's "render calls" shows the world pass's draw calls.
- **A wrong model ID:**
  - **dev run:** fails on the first frame that draws it, naming the entity and the ID, with the closest IDs;
  - **release:** logs one error per ID and skips the entity.

## API sketch
```java
package dev.ember3d.render;

/**
 * Shows a glTF model (a manifest asset of type "model") at the entity's Transform. Plain data: the engine's world
 * pass draws every entity with Transform and Model. Example:
 *   world.add(crate, new Model("model.crate"));
 */
@PublicApi
public final class Model {
    /** The manifest ID of a "model" asset; its group must be loaded when the entity is drawn. */
    public String asset;
    /** Whether the model is drawn; hidden models keep their instance. Default true. */
    public boolean visible = true;

    public Model() { }                       // for the component registry and prefabs
    public Model(String asset) { this.asset = asset; }
}
```
- **Prefab JSON:** `"Model": { "asset": "model.crate", "visible": true }`.
- **Asset ID constants** are the game's own, as for every other asset type.
- **`Renderer`:** no new methods. `renderCallsLastFrame()` now counts the world pass's draw calls.
- **Internal, not public:**
  - `render.internal.WorldPass`: the gdx-gltf scene list, instances per entity, the shader provider, the placeholder
    lights;
  - `render.internal.Glsl`: the version prefix per platform;
  - `assets.internal.ModelLoading`: registers gdx-gltf's asset loaders.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** one manifest entry, then `world.add(entity, new Model("model.crate"))`. The model is visible by
  default; nothing else is required.
- **Names:** `Model` and `asset`, as in other engines' "model" or "mesh renderer"; `visible` as in libGDX and
  Scene2D. The name matches libGDX's `g3d.Model`, which games do not use through Ember3D (see "Risks").
- **Units and conventions:** glTF is Y up, right-handed and in metres, the same as F3-001. The model's root sits at
  the entity's origin.
- **Per-frame calls:** none from games. The engine's world pass reads the components every frame without
  allocating: instances are cached per entity, and matrices are written into existing objects.
- **Cost:** the first draw of an entity creates its instance (an allocation, once). Changing `asset` on a live
  entity replaces the instance on the next frame.
- **Internal state:** the component is plain data. The engine keeps instances in its own map and hands nothing out.
- **Misuse:**
  - unknown ID: "Model on entity 12 ('crate-3') names 'model.crat', which the manifest does not list; closest:
    model.crate";
  - group not loaded: "Model 'model.boss' on entity 40 is in group 'level2', which is not loaded; call
    assets.loadGroup(\"level2\") first";
  - wrong type: "'tex.crate' on entity 12 is a texture, not a model";
  - null `asset`: "Model on entity 12 has no asset ID".

## Data model
- **Manifest entry:** `{ "id": "model.crate", "path": "models/crate.gltf", "type": "model", "group": "global" }`.
  A `.gltf` file's buffers and images load with it. The asset tool already finds them for the manifest's
  completeness check.
- **Component fields:** `asset` (string), `visible` (boolean). Both work in prefabs, hot reload and the inspector
  (F3-003, F3-006).
- **Engine state, not saved:** entity → (asset ID, asset generation, model instance).

## Dependencies
- libGDX (`g3d`, `ModelBatch`), already in the register.
- gdx-gltf 2.3.0 (register, accepted 2026-12-04): `GLTFAssetLoader`/`GLBAssetLoader`, `SceneAsset`, `Scene`,
  `PBRShaderProvider`, `SceneManager` or its parts.
- Engine: `ember.ecs`, `ember.assets`, `ember.data`, `ember.app` (the render hooks).
- **Architecture rule:** `net.mgsx.gltf..` may be used only from `dev.ember3d.render.internal` and
  `dev.ember3d.assets.internal`. Kits, demos and games may not use it.

## Lifecycle/resource ownership
- **Model assets** belong to `Assets`, loaded and unloaded with their groups, as every asset.
- **Instances** belong to the world pass:
  - created on the first frame that draws the entity;
  - dropped when the entity is destroyed, the component removed, `asset` changed, or the asset reloaded;
  - all dropped when the scene exits.
  
  Instances share the asset's meshes, so dropping one frees no GL memory.
- **Shaders** belong to the world pass, compiled on first use, disposed with the renderer.
- **Context loss:** meshes and textures follow libGDX's managed-resource rules. Shaders are recreated when the
  context comes back. The acceptance check covers pause and resume, and a forced context loss if the developer's
  phone allows one (see "Risks").

## Error handling
- **Manifest:** a `model` entry whose path is not `.gltf` or `.glb` is a manifest problem, reported with the
  others.
- **Loading:** a broken glTF file fails its group's load with `AssetLoadException`, naming the file and gdx-gltf's
  message.
- **Drawing:** the misuse cases above throw `IllegalStateException` in dev runs. In release they log once per ID and
  skip the entity.
- **Shader compile errors** throw with the shader log. I3-110 adds the error shader.

## Performance considerations
- **No allocation per frame** in the world pass once instances exist, checked by an allocation test in the style of
  F3-001's.
- **Draw calls:** one per mesh part. The S3-01 scene drew 51 models in 53 colour draw calls.
- **Budgets:** the low-poly tier holds 60 fps with 50 models on the developer's phone; desktop stays under 1 ms of
  render work. Emulator numbers are recorded, not enforced (as F3-009).
- **Loading:** a model's first draw creates its instance; loading screens stay with groups (F-008).

## Worked example
```json
// assets/manifest.json
{ "version": 1, "assets": [
  { "id": "model.crate", "path": "models/crate.gltf", "type": "model", "group": "global" }
] }
```
```java
@Override
protected void enter(EngineContext ctx) {
    int crate = world().create();
    Transform transform = new Transform();
    transform.position.set(0f, 0f, -3f);
    world().add(crate, transform);
    world().add(crate, new Model("model.crate"));
}
```
In a prefab file: `{ "version": 1, "components": { "Model": { "asset": "model.crate" } } }`, spawned with
`ctx.prefabs().spawn(world(), "prefab.crate", x, y, z)`.

## Acceptance criteria
1. `ember-core` builds with gdx-gltf as an `implementation` dependency, and the architecture rule holds:
   `net.mgsx.gltf` is used only from `render.internal` and `assets.internal`.
2. A `model` manifest entry loads `.gltf` (with external and embedded buffers) and `.glb`. Two models loaded in one
   group both render correctly, which guards the S3-01 loader bug.
3. `assetTool` writes `model` entries for `.gltf` and `.glb` files.
4. An entity with `Transform` and `Model` is drawn at its interpolated world matrix. It is hidden by
   `visible = false`, and dropped when the component or entity goes. Changing `asset` swaps the model.
5. The misuse cases give the messages above, in dev runs.
6. A dev-run edit of a `.gltf` file reloads it in place.
7. On desktop (GL 3.3 core) and Android (ES 3.x), the check demo shows the S3-01 test models with no GL errors, and
   comes back after pause and resume.
8. The world pass allocates nothing per frame after the first draw.
9. `renderCallsLastFrame()` reports the world pass's draws.
10. The offline build passes: all tests, the module check and the Android API check.

## Tests
- **Unit:**
  - the manifest accepts `model` entries and rejects other extensions;
  - the `Model` component works in the registry, prefabs and hot reload of prefab data;
  - the misuse messages.
- **Asset tool:** `model` entries for `.gltf` and `.glb`, with references checked.
- **Architecture:** the `net.mgsx.gltf` rule, plus the existing rules.
- **Integration, headless:**
  - the world pass's bookkeeping (instance created, dropped, swapped) runs without GL through a seam that stubs the
    draw;
  - glTF parsing of the test models runs headless where gdx-gltf allows it, otherwise in the desktop check.
- **Allocation:** the world pass loop with 50 entities, after warm-up.
- **Manual:** the check demo on desktop, the API 23 emulator and the developer's phone, including pause and resume.

## Implementation notes (I3-100, 2026-12-04)
- **Decisions:** Q1: the check demo is `demos/demo-shaders` (started now, grown until I3-170). Q2: the placeholder
  light (ambient 0.45, one directional light) until I3-130.
- **Code:**
  - `render.Model` (public);
  - `render.internal.WorldPass`, `ModelInstances` (GL-free bookkeeping) and `Glsl`;
  - `assets.internal.ModelLoading` (gdx-gltf's `GLTFAssetLoader`/`GLBAssetLoader`; each load parses with a new
    loader, and a `.gltf` file's images load as managed textures);
  - `AssetManifest.Type.MODEL`, `ComponentRegistry` registers `Model`;
  - `GdxRenderer.drawWorld` is called by `EmberGame` after the game's `RENDER` systems.
- **The world pass** uses gdx-gltf's `SceneManager` with a counting `SceneRenderableSorter` for the draw calls. It
  creates no GL objects until a world has a model, so scenes without models (and the headless tests) never touch
  gdx-gltf's shaders.
- **Asset tool:** `.gltf` and `.glb` files get `model` entries with the ID `model.<name>`; HDR environments still wait.
- **Architecture:** rule `gltfOnlyInternalRule` (gdx-gltf only in `render.internal` and `assets.internal`), and
  `net.mgsx.gltf` types count as hidden in public signatures.
- **Checked (2026-12-04):**
  - desktop (RTX 4070, GL 3.3 core): 51 models, 51 draw calls, 180 fps with vsync, engine 0.07 ms
    (`F3-010-desktop.png`);
  - the developer's phone (Adreno 620, ES 3.2): 51 draw calls, 60 fps, and back after home and back
    (`F3-010-phone.png`, `F3-010-phone-resumed.png`);
  - hot reload: changing `pawn.gltf`'s colour in a dev run reloaded it in 1 ms and the pawns changed. A file the
    parser rejects (a UTF-8 byte-order mark, written by PowerShell) kept the old version with a logged error.
- **Not checked:** the API 23 emulator; a forced context loss; allocations inside gdx-gltf's `SceneManager.render()`
  (the engine's own per-entity loop is covered by an allocation test).
- **Seen on the phone:** the engine's time per frame is 15.2 ms with 51 draw calls, the same as S3-01's 154. The time
  is spent waiting on vsync or the driver, not on draw calls.

## Risks/open questions
- **Q1 — where the check runs:** the task needs a demo that shows models.
  - **Proposed:** start `demos/demo-shaders` now (planned as I3-170) with a model scene, and grow it task by task.
  - **Alternatives:** add models to `demo-empty`, which changes F3-009's demo; or reuse the kept `spike-s3-01`.
- **Q2 — the placeholder light:** a fixed sun and ambient light until I3-130. Is that acceptable, or should I3-130
  come first?
- **Name clash:** `dev.ember3d.render.Model` against libGDX's `com.badlogic.gdx.graphics.g3d.Model`. Games do not
  use the libGDX one through Ember3D, but an IDE may offer both on import. The alternative is `ModelRenderer`,
  which is longer and less common.
- **Context loss:** gdx-gltf textures made from pixmaps may not be managed by libGDX. A real context loss is hard
  to force; pause and resume may keep the context, as S3-01 noted. The task checks what it can and records the rest.
- **gdx-gltf's asset loaders:** before use, check that its `AssetManager` loaders make a new `GLTFLoader` per file.
  If not, register Ember3D's own loader.
