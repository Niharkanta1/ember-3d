# F3-015 — Outlines: inverted hulls and screen-space edges

- Status: Implemented 2026-12-04 (approved under the developer's standing approval of 2026-12-04; Q1-Q3 as
  proposed); checked on desktop and on the phone
- Phase: 1
- Module / package: `ember-core` (`ember.render`, `ember.data`)
- Depends on: F3-010 (world pass), F3-011 (shader files, `EmberShader`), F3-014 (post effects, the scene depth
  texture), ADR3-010 (inverted hulls on every tier) as amended by ADR3-011 (averaged outline normals; screen-space
  edges as a post effect on both tiers behind a phone budget)
- Tasks: I3-150

## Goal
A model gets a cartoon outline by adding one component, `Outline`, next to its `Model`. The outline is an inverted
hull: the model drawn again, front faces culled, pushed out along normals averaged per position so hard edges do not
split it, at a width that looks the same on every screen. For inner edges that hulls miss, the post effect
`ember.edges` draws lines where the scene depth jumps or folds.

## Scope
- **`Outline` component** (`ember.render`), registered for prefabs: `color` (default near-black `#1a1420`) and
  `width` in pixels of a 1080-pixel-high screen (default 2; 0 hides the outline). Scaled by the window height, so the
  line is as thick on a phone as on a monitor; never thinner than one pixel of the target drawn into (F3-014's
  low-resolution target under `ember.pixelate`).
- **The outline pass** (frame pass `outline`, F3-014's list, after `world`): every visible model with an `Outline`
  and a positive width is drawn a second time with the internal shader `ember.outline`:
  - front faces culled, depth test and depth write on, opaque;
  - each vertex pushed out in clip space along its projected averaged normal by the width;
  - skinned and morphed models run the same skinning and morphs as their colour draw (the `transform` chunk);
  - fog applies, so outlines fade with their models;
  - one draw per model part; counted in `renderCallsLastFrame()`.
- **Averaged outline normals:** at first use, each mesh of an outlined model gets an outline copy whose normals are
  the normalised sum of the normals of all vertices at the same position (positions equal within 0.1 mm). Cached per
  mesh until the assets change (hot reload); disposed with the renderer. Meshes whose indices or layout the copy
  cannot handle use their own normals (logged once). A baked second normal attribute from the Blender add-on is
  Phase 3 (Q2).
- **`ember.edges` post effect** (both tiers):
  - silhouette edges where a neighbour is farther by more than `depthThreshold` (relative to distance);
  - crease edges where the surface folds: the second difference of inverse depth (which is linear across a flat
    surface in screen space) is above `creaseThreshold`;
  - `color`, `width` (sample distance in pixels of a 1080-pixel-high screen), and fading to nothing between
    `fadeStart` and `fadeEnd` metres;
  - normals are reconstructed from depth; a normal pre-pass is not added (Q1).
- **Demo:** the props and columns of `demo-shaders` have outlines; key 7 switches `ember.edges` and key 8 the
  outlines; a preset (the sixth) shows edges with glow and grading.

## Non-goals
- Outlines from material assets or glTF `extras` (Q3); per-part outline settings.
- Outlines on transparent materials (they are drawn, but behind the transparent surface's own sorting; not tuned).
- A normal or object-ID buffer; anti-aliased edge lines.
- Outlines of instanced draws (F3-018) and decals.

## User-facing behaviour
- `world.add(e, new Outline())` on an entity with a `Model`: the next frame the model has a 2-pixel dark outline
  (first use compiles the outline variant and builds the outline mesh, milliseconds, logged in dev runs).
- `outline.width = 0` hides it; removing the component removes it.
- `renderer.postEffects().add("ember.edges")` adds lines at inner corners and silhouettes of everything drawn.

## API sketch
```java
/** Draws the entity's Model again as an outline (inverted hull). Component. */
@PublicApi
public final class Outline {
    /** Line colour; alpha is ignored (outlines are opaque). */
    public final Color color = new Color(0x1a1420ff);
    /** Pixels on a 1080-pixel-high screen, scaled with the window height; 0 hides the outline. */
    public float width = 2f;
}
```

`ember.edges` parameters (set like any post effect, F3-014):

| Name | Type | Default | Meaning |
|---|---|---|---|
| `color` | color | `#1a1420` | line colour; alpha is the line opacity |
| `width` | float | 1.5 | sample distance, pixels of a 1080-pixel-high screen |
| `depthThreshold` | float | 0.08 | silhouette: a neighbour this much farther (relative) |
| `creaseThreshold` | float | 0.25 | crease: second difference of inverse depth (relative) |
| `fadeStart` | float | 30 | metres where lines start to fade |
| `fadeEnd` | float | 70 | metres where lines are gone |

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** `world.add(e, new Outline())`; edges are one `postEffects().add("ember.edges")`.
- **Names:** outline, width, colour: the common terms; "edges" for the screen-space effect follows ADR3-011.
- **Units and conventions:** width in pixels of a 1080-pixel-high screen (a resolution-independent pixel, like the
  UI's dp but tied to the 3D view's height); distances in metres; colours linear 0-1.
- **Per-frame calls:** none; the component is read every frame without allocation.
- **Cost:** one extra draw per outlined part and the outline mesh's memory (a copy of the vertex and index data);
  edges are one full-screen pass reading five depth samples. Documented on both.
- **Internal state:** the outline material, mesh copies and the outline shader stay internal.
- **Misuse:** a negative or NaN width fails in dev runs (`"Outline on entity 7 ('crate'): width must be >= 0, got
  -1.0"`) and is treated as 0 in release builds (logged once); an `Outline` without a `Model` does nothing.

## Data model
- Component `Outline` with `color` (the `color` kind) and `width`, in prefab JSON
  `"Outline": { "color": "#000000", "width": 3 }`.
- Built-in files: `ember/shaders/outline.shader.json` (internal, like `ember.error`), `outline.vert`,
  `outline.frag`; `edges.shader.json`, `edges.frag`.
- Engine state, not saved: per drawn model an outline material; outline meshes per source mesh.

## Dependencies
- libGDX `Mesh`, `ModelBatch` (a second batch with the world pass's shader provider); gdx-gltf renderables.
- F3-014's scene depth texture for `ember.edges`.
- No new library.

## Lifecycle/resource ownership
- The world pass owns outline meshes and the outline batch; meshes are dropped and disposed when the assets'
  generation changes and when the renderer is disposed. libGDX re-creates the managed meshes after a context loss.

## Error handling
- Invalid widths as above. The outline shader failing to compile behaves as any built-in shader (error shader in dev
  runs, `ember.unlit` fallback in release builds).

## Performance considerations
- Outline draws double the draw calls of outlined models: the demo's 50 outlined models add 50 draws (desktop and
  phone budgets measured in the demo).
- The outline mesh copy is built once per mesh with a hash of positions: O(vertices), allocation only at first use.
- Per frame: no allocation (the outline pass reuses renderable pools and arrays; tested headless for the bookkeeping).
- Edges: one full-screen pass; within the phone's 60 fps with glow and vignette is the target (measured in the demo).

## Worked example
```java
int crate = world.create();
world.add(crate, new Transform());
world.add(crate, new Model("model.crate"));
Outline outline = new Outline();
outline.width = 3f;
world.add(crate, outline);

context.renderer().postEffects().add("ember.edges").set("color", 0.1f, 0.05f, 0.1f, 0.8f);
```

## Acceptance criteria
1. An entity with `Model` and `Outline` shows an even outline at hard-edged cubes (no gaps at corners) on desktop.
2. Width 2 looks the same thickness at 720p and on the phone's 1080-pixel-high screen.
3. Skinned models (the demo's pawn has no skin; checked when a skinned model is in a demo) share the code path;
   morphs and skinning come from the same chunk as the colour pass.
4. `ember.edges` draws lines at silhouettes and inner corners, fading with distance.
5. No allocation per frame in the outline pass bookkeeping; outline draws are counted.
6. Phone: the demo keeps 60 fps with outlines on and with edges on.

## Tests
- `OutlineNormalsTest` (headless, no GL): averaging on a cube's 24 vertices gives 8 corner directions; vertices
  within 0.1 mm merge; an empty mesh is handled.
- `BuiltInShadersTest`: `ember.outline` and `ember.edges` assemble as portable GLSL.
- Component registry, schema and prefab tests list `Outline`; validation message test.
- `ShadersDemoTest`: the demo's bindings include the new keys.
- Manual: desktop and phone screenshots, frame rate.

## Implementation notes
- **Engine side:** `WorldPass` collects the visible models with an `Outline` of positive width while it prepares the
  frame, and after the colour pass draws their renderables again with a second `ModelBatch` on the same
  `EmberShaderProvider`. Each drawn model has one outline material: an `EmberMaterialAttribute` naming the internal
  shader `ember.outline` and a code-made `Material` whose `outlineColor` and `outlineWidth` are copied from the
  component each frame, plus front-face culling and depth test/write. Renderables come from a pool; each one's
  `meshPart.mesh` is swapped for the outline copy from `OutlineMeshes` (its own `MeshPart` copy, so the model is
  untouched). Outline draws are added to `renderCallsLastFrame()`.
- **Averaged normals:** `OutlineNormals.average` welds positions to 0.1 mm and sums normals; `OutlineMeshes` copies
  a mesh (vertices with averaged normals, 16-bit indices) at first use and drops every copy when the assets'
  generation changes.
- **Edges:** `ember.edges` is a built-in post shader (F3-014) reading the scene depth texture; no pre-pass.
- **Checked (2026-12-04), desktop** (RTX 4070, 1280×720): outlines on 50 models without gaps at cube corners, render
  calls 52 → 102, 181 fps (vsync) (`F3-015-desktop.png`); the edges preset draws silhouettes and inner creases
  (`F3-015-desktop-edges.png`). The pawn model is skinned: its outline compiled a skinned variant
  (`boneWeight0Flag ... numBones=12`) and follows the same skinning chunk.
- **Checked (2026-12-04), phone** (Adreno 620, 2340×1080): the first run showed that `ember.outline` failed to link
  on GLES ("input v_normal not declared in output from previous stage": its fragment stage included the material
  chunks, which read varyings the outline vertex stage does not write; desktop drivers accept that). `outline.frag`
  now writes the colour with gamma and fog only, and `BuiltInShadersTest` checks that every fragment input of the
  built-in, outline and post shaders is an output of the vertex stage. After the fix: outlines on 50 models, render
  calls 102, 60 fps (`F3-015-phone.png`); the edges preset at 59 fps (`F3-015-phone-edges.png`); after home and
  relaunch the outline meshes are back and draw correctly (`F3-015-phone-resumed.png`).
- **Tests:** `OutlineNormalsTest` (3); `BuiltInShadersTest` covers `ember.outline` and `ember.edges` (2 dynamic
  tests); the component list, schema and prefab tests list `Outline`; `ShadersDemoTest` checks the new keys through
  the toggle list.
- **Deviations:** the width-validation message has no unit test (it needs a GL frame); the demo keeps the default
  width (2), which is 1.3 pixels in the 720p window.
- **Not checked:** a
  mesh with 32-bit indices (falls back to its own normals by design).

## Risks/open questions
- **Q1 — normal pre-pass:** reconstruct from depth now, add a normal pass only if creases look poor? Proposed: yes.
- **Q2 — baked outline normals:** load-time averaging now; a baked attribute with the Blender add-on (Phase 3).
  Proposed: yes.
- **Q3 — outlines in materials:** component only for now; material and `extras` settings when the first game asks.
  Proposed: yes.
- Risk: meshes with 32-bit indices (large levels) fall back to their own normals; levels are usually not outlined.
