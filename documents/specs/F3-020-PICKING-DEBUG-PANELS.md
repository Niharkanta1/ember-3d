# F3-020 — Picking, 3D debug drawing and render panels

- Status: Implemented (I3-200, 2026-12-06; approved under the developer's standing approval of 2026-12-04)
- Phase: 1
- Module / package: `ember-core` (`dev.ember3d.render`, `dev.ember3d.render.internal`, `dev.ember3d.debug`,
  `dev.ember3d.app`); `ember-devtools`; `demo-shaders`
- Depends on: F3-002 (pointer rays), F3-004 (debug overlay, renderer), F3-006 (dev tools), F3-010 (models),
  F3-011 (materials and shaders), F3-013 (lighting), F3-014 (post effects), F3-019 (cameras); ADR3-011 §6 (the
  shader panel)
- Tasks: I3-200

## Goal
Phase 1's tools (ROADMAP: "picking with rays; 3D debug drawing; render panels in the dev tools"):
- **Picking:** turn a pointer ray into "which entity is under the mouse or finger", for games (tap to select, click a
  unit) and for the dev tools (click to inspect).
- **3D debug drawing:** the F3 overlay draws lines, boxes, spheres, axes and rays in the world. Today its world
  shapes are Ember2D's 2D ones and Ember3D never draws them.
- **Render panels:** the dev tools gain Camera, Lighting and Shaders panels. The Shaders panel is the one ADR3-011
  promises: shaders and their variants, parameters edited live, post effects switched on and off.

## Scope
- **Picking (`ember.render`, new `Picking` interface as `renderer.picking()`, and a `PickHit` result):**
  - `pick(world, ray, hit)`: the nearest entity with a visible `Model` whose bounding box the ray hits in front of its
    origin. The box is the model asset's local box (all its nodes, bind pose), placed by the entity's world matrix
    (rotation and scale included: an oriented box). `hit` gets the entity, the distance along the ray and the point.
  - `pick(world, ray, filter, hit)`: the same, only entities the `IntPredicate` accepts (for example "has `Unit`").
  - `bounds(world, entity, out)`: the entity's model box in world space as an axis-aligned box (the 8 corners of the
    oriented box, enclosed). False when it has no model or the asset is not loaded.
  - Uses the latest world matrices (the simulation's, not the interpolated drawing), so picking in `UPDATE` agrees
    with game logic. Hidden models (`visible = false`), entities with no `Transform`, and assets not yet loaded are
    skipped. Instanced models are picked like any other.
  - Local boxes are computed once per asset and kept until the asset generation changes (hot reload).
- **3D debug drawing (`DebugOverlay`):**
  - New: `line(x1, y1, z1, x2, y2, z2, color)`, `box(BoundingBox, color)`, `box(BoundingBox local, Matrix4
    transform, color)` (an oriented box), `sphere(x, y, z, radius, color)` (three circles), `axes(x, y, z, size)`
    (X red, Y green, Z blue), `ray(Ray, length, color)`, `cross(x, y, z, size, color)` (a point marker).
  - The 2D shapes become ground shapes on the plane y = 0, in X and Z: `line(x1, z1, x2, z2, color)`,
    `rect(x, z, width, depth, color)`, `circle(x, z, radius, color)`. This matches planar collision on XZ (ADR3-005)
    and keeps the carried-over calls meaningful.
  - Shapes are kept as line segments, drawn once with the world camera after the post effects and before the UI,
    without depth test (always visible, not pixelated), then forgotten, as before. At most 20,000 segments a frame;
    more are dropped with a warning once.
  - As before, every call does nothing while the overlay is hidden, so game code never checks.
  - `DebugCanvas` (the drawing backend, not called by games) becomes 3D lines plus the panel: `line(x1, y1, z1, x2,
    y2, z2, color)` replaces the 2D `line`, `rect` and `circle`.
  - The engine now actually calls `renderWorld` (Ember3D only drew the panel so far).
- **Dev tools:**
  - **Picking:** with the dev tools shown, Ctrl + left click in the world (not on a panel) selects the entity under
    the mouse for the Inspector; Ctrl + click on nothing clears the selection.
  - **Debug draw panel:** the overlay toggle, plus "Selection bounds" (on by default: the selected entity's oriented
    box in yellow and its axes), "All model bounds", "Light ranges" (point light spheres, spot light cones as four
    lines and a circle, directional light directions) and "Origin axes". These are drawn through the overlay, so
    they need it visible; ticking one shows the overlay.
  - **Camera panel:** the world camera's position, direction, field of view, near and far (field of view, near and
    far editable), and every `TopDownCamera` and `OrbitCamera` in the world with its `enabled` box, so one can switch
    rigs.
  - **Lighting panel:** every `Lighting` field (ambient, default sun, shadows, shadow distance, map size, bias, fog)
    edited live, `lighting.problem()` shown, and the number of directional, point and spot lights.
  - **Shaders panel (ADR3-011):**
    - the shaders compiled for drawing, each with its number of compiled variants and its problem, if any
      (`Materials.shaderReport`);
    - the post effect chain: each effect's `enabled` box and its parameters edited live;
    - the selected entity's material (`Model.material` or the model's own): its shader and its parameters edited
      live (this changes the shared material, as in code; the panel says so).
  - **Frame panel:** also shows decals in use and their capacity, and the compiled shader variants.
- **Public additions for the panels:**
  - `Material` and `PostEffect`: `paramCount()`, `paramName(index)`, `paramType(index)` (the shader file's type name:
    `"float"`, `"vec2"`, `"vec3"`, `"vec4"`, `"color"`, `"int"`, `"bool"`, `"texture"`), in declaration order.
    Values are read with the existing `getColor` (four numbers for any vector) and `getFloat`, written with `set`.
  - `Materials.shaderReport(List<String> out)`: one line per shader compiled for drawing.
  - `Renderer.shaderVariants()`: compiled variants alive now.
- **`demo-shaders`:** key `P` toggles a pick mode (and turns the overlay on): the model under the mouse, or under
  the last touch on a phone, is picked each frame, the overlay draws its oriented box and a cross at the hit point,
  and the caption names it. This shows picking and the 3D overlay on desktop and on the phone.

## Non-goals
- **Triangle-precise picking** and colliders: Phase 2's planar collision has ray casts against colliders. Boxes are
  enough to select models and for tools.
- **Skinned bounds:** animated models are picked by their bind-pose box (animation comes in Phase 2).
- **Depth-tested debug lines** and line width: lines are always on top and one pixel wide.
- **Render views** (wireframe, normals, overdraw, a shadow map preview): Phase 10 (polish), when the editor needs them.
- **Editing shader source in the panel:** files are edited in an editor and hot-reloaded (F3-011).
- **Saving panel edits** to material or prefab files: the in-game editor (Phase 11).

## User-facing behaviour
```java
// in an UPDATE system: select the unit under a tap
if (input.justTouched()) {
    if (renderer.picking().pick(world, input.pointerRay(ray), hit)) {
        selected = hit.entity;               // hit.point is where the ray met the box
    }
}
// draw it every frame (only shows while F3 is on)
context.debug().box(bounds, Color.YELLOW);
context.debug().axes(0f, 0f, 0f, 1f);
```
In the dev tools: Ctrl + click a model to inspect it; Panels → Shaders to tune a material or a post effect live.

## API sketch
```java
package dev.ember3d.render;

@PublicApi public interface Picking {
    /** The nearest entity whose model box the ray hits in front of its origin; false and hit cleared if none. */
    boolean pick(World world, Ray ray, PickHit hit);
    /** As above, only entities the filter accepts. */
    boolean pick(World world, Ray ray, IntPredicate filter, PickHit hit);
    /** The entity's model box in world space (axis-aligned). False when it has no model or the asset is not loaded. */
    boolean bounds(World world, int entity, BoundingBox out);
    /** The model's box in its own space and the entity's world matrix, for an oriented box. False as above. */
    boolean localBounds(World world, int entity, BoundingBox outLocal, Matrix4 outTransform);
}

@PublicApi public final class PickHit {
    public int entity = World.NONE;
    public float distance;                       // metres along the ray (the ray's direction has length 1)
    public final Vector3 point = new Vector3();
    public PickHit clear();
}

public interface Renderer {
    Picking picking();
    /** Compiled shader variants alive now (dev tools). */
    int shaderVariants();
}

public interface Materials {
    /** One line per shader compiled for drawing: ID, compiled variants, problem if any. Returns out. */
    List<String> shaderReport(List<String> out);
}

public final class Material {        // and the same three on PostEffect
    public int paramCount();
    public String paramName(int index);
    public String paramType(int index);   // "float", "vec2", "vec3", "vec4", "color", "int", "bool", "texture"
}

package dev.ember3d.debug;
public final class DebugOverlay {
    // ground shapes on y = 0 (renamed parameters; same signatures as before)
    public void line(float x1, float z1, float x2, float z2, Color color);
    public void rect(float x, float z, float width, float depth, Color color);
    public void circle(float x, float z, float radius, Color color);
    // 3D
    public void line(float x1, float y1, float z1, float x2, float y2, float z2, Color color);
    public void box(BoundingBox box, Color color);
    public void box(BoundingBox local, Matrix4 transform, Color color);
    public void sphere(float x, float y, float z, float radius, Color color);
    public void axes(float x, float y, float z, float size);
    public void ray(Ray ray, float length, Color color);
    public void cross(float x, float y, float z, float size, Color color);
    public void renderWorld(DebugCanvas canvas, Matrix4 worldProjection);   // engine hook, now called
}

public interface DebugCanvas {
    void beginLines(Matrix4 projection);
    void line(float x1, float y1, float z1, float x2, float y2, float z2, Color color);   // replaces line/rect/circle
    void endLines();
    // panel, text: unchanged
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** `renderer.picking().pick(world, input.pointerRay(ray), hit)`; one call per debug shape.
- **Names:** pick, hit, bounds, box, sphere, axes, ray, cross: the usual tool vocabulary.
- **Units and conventions:** metres, Y up, world space; ground shapes take X and Z.
- **Per-frame calls:** `pick` and the debug calls allocate nothing (scratch fields; the filter is the caller's
  object); shapes go into a float array that grows only past its largest frame. The panels are dev-only and may
  allocate.
- **Cost:** `pick` is linear in the number of models (a ray against a box per model: some hundred nanoseconds
  each); fine for clicks and for one pick a frame. Debug shapes cost nothing while the overlay is hidden.
- **Internal state:** the box cache and the segment buffer are private.
- **Misuse:** a null ray, world or hit throws `NullPointerException` with the argument's name; picking in a world the
  renderer does not draw works (boxes come from the assets).

## Data model
- No new components or assets. No saved data. The panels' options are not saved (as F3-006).

## Dependencies
- Engine: `ember.render` uses `ember.ecs` and `ember.assets` as today; `ember.debug` uses only libGDX math;
  `ember-devtools` uses `ember.camera` (Camera panel) and `ember.render` public API.
- No new libraries.

## Lifecycle/resource ownership
- The box cache belongs to the renderer and is cleared when the asset generation changes.
- Shapes live one frame. The overlay's canvas is created on first use, as today.

## Error handling
- A model whose asset fails to load is skipped by picking (the world pass reports it).
- More than 20,000 segments in a frame: the rest are dropped, warned once.
- A panel that throws is logged and the game keeps running (F3-006).

## Performance considerations
- Picking over the 379 entities of `demo-shaders` must stay under 0.1 ms on desktop (measured in a test as a
  rough bound, not a benchmark).
- The overlay draws all segments in one `ShapeRenderer` batch (it flushes per 5,000 vertices internally).

## Worked example
A tap-to-select strategy view:
```java
final class SelectSystem extends EntitySystem {
    private final Ray ray = new Ray();
    private final PickHit hit = new PickHit();
    private final IntPredicate units = e -> world.get(e, Unit.class) != null;
    ...
    @Override protected void process(int entity, float delta) { }
    @Override protected void end() {
        if (input.justTouched() && picking.pick(world, input.pointerRay(ray), units, hit)) {
            selection.set(hit.entity);
        }
    }
}
```

## Acceptance criteria
1. A ray straight at a model's box hits it at the box's near face (distance and point within 1 mm); a ray beside
   it misses; a model behind the ray's origin is not hit.
2. Of two models on the ray, the nearer one is picked; the filter skips rejected entities; hidden models are skipped.
3. Rotated and scaled entities are picked by their oriented box (a ray through the corner region of the axis-aligned
   box of a rotated model misses when it misses the oriented box).
4. `bounds` returns the world box of a translated, rotated and scaled entity; false without a model or loaded asset.
5. The box cache follows hot reload (a new generation recomputes).
6. `pick` allocates nothing after the first call.
7. Debug shapes: each 3D call produces the expected segments (a box 12, a sphere three circles, axes 3 in their
   colours); ground shapes lie on y = 0 in X and Z; nothing is recorded while hidden; the cap drops and warns once.
8. The engine draws the overlay's world shapes after the post effects (a recording canvas sees the segments).
9. `Material` and `PostEffect` list their parameters in declaration order with their type names;
   `Materials.shaderReport` lists the compiled shaders with variant counts.
10. Dev tools: Ctrl + click selects; the Camera, Lighting and Shaders panels open and edit live (checked by running
    the dev launcher of `demo-shaders`, with screenshots).
11. `demo-shaders`' pick mode works on desktop and on the phone (screenshots).
12. `gradlew build :ember-android:lint --offline` passes; architecture rules hold.

## Tests
- `PickingTest` (headless, glTF test models): criteria 1-6.
- `DebugOverlayTest` (updated) with a recording canvas: criteria 7 and the ground shapes.
- `EmberGameRenderTest` or a new test: criterion 8.
- `MaterialTest`, `PostEffectsTest`, `MaterialLibraryTest`: criterion 9.
- `ShadersDemoTest`: the pick key is bound.
- Dev tools panels are drawn by ImGui and checked by running them (as F3-006).

## Risks/open questions
1. **Boxes, not triangles.** Hollow or L-shaped models are picked by their box. **Proposed: accept for Phase 1;
   Phase 2 casts against colliders.**
2. **Ground shapes reinterpreted** (2D x, y become X, Z on y = 0). Nothing in Ember3D calls them yet. **Proposed:
   yes.**
3. **Lines over everything, after post effects.** Simpler and readable; depth-tested lines can come later.
   **Proposed: yes.**
4. **Picking uses the simulation's matrices,** not the interpolated ones drawn on screen; at most one fixed step
   apart (1/60 s of movement). **Proposed: yes,** so picking and game logic agree.
5. **Editing a shared material in the panel** changes every model using it. **Proposed: yes, with a note in the
   panel;** a per-entity override is `MaterialParams` in the Inspector.

## Implementation notes (2026-12-06, I3-200)
- **Picking:** `ModelPicker` (`render.internal`) implements `Picking`. It moves the ray into the model's own space
  with the inverse world matrix and runs the slab test there; the ray parameter is the same in both spaces, so the
  distance comes out in world metres. Local boxes come from a `ModelInstance` of the asset, once per asset and
  generation. The family is cached per world, so a pick allocates nothing. Measured in `PickingTest`: 0.035 ms for
  a pick over 400 models on the desktop JVM.
- **Debug overlay:** every shape is stored as line segments (six floats and a colour), so `DebugCanvas` has one line
  call. `EmberGame` now calls `renderWorld` after `renderer.endFrame` (post effects) and before the UI, with the
  camera's combined matrix and the depth test off.
- **Dev tools:** a new `RenderPanels` class holds picking, the debug draw options and the Camera, Lighting and
  Shaders panels; `Panels` calls it. Edit fields are 170 pixels wide so their labels fit.
- **Run on desktop** (`gradlew :demos:demo-shaders:desktop:run`, dev tools with F1):
  - Ctrl + click selected the island and a prop (`F3-020-desktop-selection.png`: the prop's oriented box and axes,
    its material `material.metal` on `ember.pbr`, which declares no parameters).
  - The Shaders panel listed 15 variants over 11 material shaders and the post effects; light ranges drew four point
    light circles and a spot cone (`F3-020-desktop-shaders-lights.png`).
  - The post effect parameters showed and changed live (vignette strength 0.45 to 1.0 typed into the field;
    `F3-020-desktop-post-params.png`). Unticking the orbit rig in the Camera panel stopped the camera.
  - Pick mode (P) boxed the column under the mouse at 180 fps (`F3-020-desktop-pick-mode.png`). No errors or
    warnings in the log.
- **Run on devices** (debug APK, pick mode by `adb shell input keyevent KEYCODE_P`, then a tap):
  - phone: picked `prop-19`, box and hit cross drawn, 58 fps, engine 11.9 ms (`F3-020-phone-pick-mode.png`);
  - API 23 emulator: picked the island, the box drawn over the glow and edges preset, 39 fps
    (`F3-020-emulator-pick-mode.png`). No exceptions in either logcat.
- **Deviations:**
  - Criterion 8 (lines after the post effects) is checked by running, not by a test: the overlay's canvas is made
    inside `EmberGame` and needs GL. The screenshots show the lines unpixelated over the pixelate and glow presets.
  - The Frame panel shows decals and shader variants, as planned; the Debug draw panel also shows the segments
    queued this frame.
- **Android API check:** the first version of `shaderReport` used `String.lines()`, which Android lint rejects
  for API 23 (it needs API 33); it now cuts at the first line break itself. The device runs above used the APK built
  before that change; the shader report is only called by the desktop dev tools.
- **Risks / found while running:**
  - A click on a dev tools panel also reaches the game (it advanced the demo's preset), because ImGui decides that
    it wants the mouse one frame late. This was so before F3-020 (F3-006's capture); not changed here.
  - Big flat models (the island) win picks where a small model stands on them only when the ray enters the big box
    first; picking prefers the nearest box entry, as specified (risk 1).

