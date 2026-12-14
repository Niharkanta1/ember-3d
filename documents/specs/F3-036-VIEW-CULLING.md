# F3-036 — View culling

- Status: Implemented (I3-405, 2026-12-14; spec approved by the developer 2026-12-14, open questions taken as
  proposed)
- Phase: 3
- Module / package: `ember-core` (`dev.ember3d.render`, `dev.ember3d.render.internal`, `dev.ember3d.debug`);
  `demos/spike-s3-08` (measurement only)
- Depends on: F3-010 (models and the world pass), F3-013 (lights and shadows), F3-015 (outlines), F3-018
  (instancing), F3-026 (animation hook), spike S3-08 (consequence 2: culling before streaming)
- Tasks: I3-405

## Goal
Stop drawing what the camera cannot see. Today the world pass draws every model in the world every frame: a loaded
sector of 20 rooms is 534 render calls on the phone, more than twice S3-07's budget of 250, though the game's camera
sees two or three rooms. With culling, a model outside the camera's view is skipped in the colour pass and the
outline pass, and a model outside the shadow map's box is skipped in the shadow pass, so the cost of a frame follows
what is on screen, not what is loaded. This comes before sector streaming (I3-430), which keeps neighbouring rooms
loaded.

## Scope
- **Bounding spheres:** each drawn model already has a bounding sphere in its own frame (computed once from its
  instance's bounds, used to pick its point and spot lights, F3-013). Every frame the world pass moves it by the
  entity's interpolated world matrix and scales its radius by the largest axis scale. Culling uses this sphere; no new
  per-model data is made.
- **Colour and outline passes:** a model whose world sphere is entirely outside the camera's frustum is not drawn,
  not outlined and does not choose lights.
- **Shadow pass:** when the directional light casts shadows, a model whose sphere is entirely outside the shadow
  light's box (its orthographic camera, `Lighting.shadowDistance` around the camera's view, F3-013) casts nothing and
  is not drawn into the shadow map. A model can be outside the view but inside the shadow box (its shadow falls on
  screen), and is then drawn in the shadow pass only.
- **Instanced models** (F3-018): each instance is tested against the camera's frustum before it is added to its
  group, so a group draws only the instances on screen (still one draw call). Instanced models cast no shadow
  (F3-018), so the shadow box does not apply.
- **Skinned models:** their bounds are those of the bind pose, and an animation can reach outside them (an arm, a
  weapon swing). Their sphere's radius is doubled for culling (`SKINNED_MARGIN` = 2), so a character is culled only
  when it is well out of view.
- **Animation keeps running:** a culled model that has an animation controller is still advanced by the frame's
  delta, as now, so clips, loops and animation events (F3-026, `AnimationFinished`) behave the same whether a model is
  on screen or not. Culling saves draw calls, not animation CPU (animation level of detail is later work).
- **`Model.cull`** (new field, default `true`): `false` draws the model whatever the frustum says, for models whose
  vertices a shader moves far from their bounds (a vertex-animated flag, a sky dome).
- **Statistics:** `Renderer.culledLastFrame()` (new) gives the models skipped by the colour pass in the last frame
  (instances counted one by one). The debug overlay shows it after the render calls: `render calls 140 (culled 410)`.
- **Off switch:** `EngineConfig.viewCulling` (new, default `true`), read when the renderer starts, for comparing
  and for bug hunting. Changing it at run time is not supported.
- **Decals, particles and billboards** (F3-018, F3-031) are not culled per item: each draws all its items in one
  call, which culling cannot reduce.
- **Measuring:** `demos/spike-s3-08` gets a "game camera" view (key C, or a two-finger tap) that looks at the start
  room from the top-down game camera's height and angle (GD3-001: about 20 m away, 55° down), so render calls can be
  compared with culling on and off on desktop, the API 23 emulator and the phone.

## Non-goals
- **Occlusion culling** (rooms behind walls): the camera looks down on rooms with low walls; not worth it now.
- **Distance culling and levels of detail:** S3-05 (Phase 9).
- **Spatial structures** (a grid or tree to avoid testing every model): one sphere test per model is cheap at the
  first game's counts (about 650 models a sector, a few microseconds each on the phone); a structure is for Phase 9's
  500 units if S3-05 shows a need.
- **Animation level of detail** (skipping or slowing animation off screen): a separate decision, because it changes
  game behaviour (events, timing).
- **Culling lights:** point and spot lights are already chosen per visible model.
- **Picking:** unchanged; it tests node boxes, not what is drawn.

## User-facing behaviour
Nothing to do: culling is on. A game sees fewer render calls when the camera shows part of the world.
```java
// A shader moves this model's vertices far outside its bounds: draw it always.
world().get(flag, Model.class).cull = false;

// Comparing (desktop launcher or tests): turn culling off for the run.
config.viewCulling = false;

int skipped = context().renderer().culledLastFrame();
```

## API sketch
```java
package dev.ember3d.render;

public final class Model {
    /** False draws the model even when its bounds are outside the view (a shader moves its vertices). */
    public boolean cull = true;
}

public interface Renderer {
    /** Models skipped by view culling in the last frame (each instance of an instanced model counts). */
    int culledLastFrame();
}

package dev.ember3d.app;
public final class EngineConfig {
    /** Skip models outside the camera's view and the shadow box (F3-036). Read once at start. */
    public boolean viewCulling = true;
}

package dev.ember3d.render.internal;

/** The culling tests the world pass uses; libGDX types only, no GL, so it is tested headless. */
final class ViewCulling {
    static final float SKINNED_MARGIN = 2f;
    /** Frustums of the frame: the camera's, and the shadow light's when it casts (null otherwise). */
    void begin(Camera camera, Camera shadowCamera, boolean enabled);
    boolean inView(float x, float y, float z, float radius);
    boolean castsShadow(float x, float y, float z, float radius);
    int culled();        // counted by the world pass through skipped()
    void skipped();
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** nothing to call; on by default.
- **Names:** "cull" and "culled" are the usual words; `Model.cull` reads as "may be culled".
- **Units and conventions:** world metres; spheres from the model's bounds.
- **Per-frame calls:** `culledLastFrame()` is a read. The world pass's tests allocate nothing.
- **Cost:** one sphere-frustum test per model per pass (six plane tests), against the draw calls saved.
- **Internal state:** `ViewCulling` is internal; the public surface is one field, one getter and one config flag.
- **Misuse:** a model with wrong bounds (a shader that moves vertices) can vanish at the screen's edge: the guide
  names `Model.cull = false` for that.

## Data model
- `Model.cull` is a component field, so prefabs and level node properties can set it (`"Model.cull": false`), and the
  component schema lists it.
- `EngineConfig.viewCulling` joins the engine config.

## Dependencies
- libGDX `Frustum` (`Camera.frustum.sphereInFrustum`) and gdx-gltf's `DirectionalShadowLight` camera, both already
  used. No new libraries; no new package dependency (`render.internal` already uses both).

## Lifecycle/resource ownership
- No new resources. The shadow camera belongs to the shadow light (`SceneLights`); `ViewCulling` keeps references
  for one frame.

## Error handling
- None new. A model whose bounds are empty (no meshes) has radius 0 and is culled only by its centre, as today's light
  choice treats it.

## Performance considerations
- Saves: on the phone with a sector loaded and the game camera, render calls from 534 to roughly the rooms on screen
  (expected 100–200), and the CPU of submitting them.
- Costs: one sphere test per model and pass, a few microseconds a frame for 650 models.
- The shadow pass is the larger share of a frame's draws when shadows are on: culling it to the shadow box (30 m by
  default) bounds it the same way.
- No allocation per frame (a test checks the culling helper; the frame test of `EmberGameRenderTest` still applies).

## Worked example
The camera is the game camera over the start room of a sector loaded at (0, 0): 20 rooms on 12 m cells.
- A crate in the start room, sphere radius 0.7 m, on screen → drawn, outlined, casts a shadow.
- A pillar in the next room east, just beyond the screen's right edge but within 30 m of the view's centre → not in
  the colour pass, drawn in the shadow pass (its shadow may fall on screen).
- A wall four rooms away → in neither frustum: skipped; `culledLastFrame()` counts it.
- An enemy (skinned, bind-pose radius 1 m, culled with 2 m) half a metre beyond the screen's edge → still drawn.
- The same enemy far away, playing its death clip → not drawn, but its clip advances and `AnimationFinished` fires on
  time.

## Acceptance criteria
1. `ViewCulling.inView` is false only for spheres entirely outside the camera's frustum (tested against a
   perspective camera: inside, outside on each side, crossing a plane, behind the camera, beyond far).
2. `castsShadow` tests the shadow camera's box and is false for all spheres when there is no shadow camera; with
   culling disabled both tests are always true.
3. Skinned models use twice their radius; `Model.cull = false` models are always drawn.
4. The world pass skips culled models in the colour and outline passes and draws shadow-only models in the shadow
   pass only; instanced groups hold only the instances in view; culled animated models still advance (headless where
   the pass allows, otherwise shown in the demo run).
5. `Renderer.culledLastFrame()` and the overlay report the skipped models; `EngineConfig.viewCulling = false` turns
   culling off.
6. The culling helper allocates nothing per frame (a test measures it); `EmberGameRenderTest`'s no-allocation frame
   test still passes.
7. Measured with S3-08's game camera on desktop, the API 23 emulator and the phone, culling on and off: render calls
   and frame times recorded in the implementation notes, with screenshots; on the phone the game camera's render
   calls are under S3-07's 250.
8. `demo-arena` and `demo-shaders` look the same as before on desktop (no model vanishing at the screen's edges,
   shadows from off-screen casters kept).
9. `gradlew check` passes (apart from the known `ParticlesAllocationTest` failure, which predates this task).

## Tests
- `ViewCullingTest` (headless, real `PerspectiveCamera` and `OrthographicCamera`): criteria 1–3 and 6.
- `ModelTest` / `ComponentSchemaTest`: the new `cull` field; `EngineConfigTest`: the new flag.
- `DebugOverlayTest`: the culled count in the text.
- `WorldPassTest` where the world pass can run headless (it binds without GL today); the rest of criterion 4 and
  criteria 7–8 by running the demos.

## Risks/open questions
1. **Skinned margin 2×:** generous, so characters never pop at the edge; it keeps a few off-screen characters drawn.
   **Proposed: 2, a constant; revisit with measurements.**
2. **Animation keeps running while culled:** behaviour stays the same on and off screen, but saves no CPU; the phone's
   CPU cost of 24 animated characters (S3-07, chapter 02) remains. **Proposed: keep running now; animation level of
   detail as its own task later.**
3. **Cull the shadow pass to the shadow box:** objects beyond the box cast no shadow today either (they fall outside
   the shadow map), so nothing visible changes. **Proposed: yes.**
4. **An off switch in `EngineConfig`, read once:** enough to compare and to rule culling out when hunting a bug.
   **Proposed: yes; no run-time toggle.**
5. **The S3-08 spike as the measuring scene:** it already loads a full sector on all three devices; the game camera
   view is a small addition to a throwaway module. The alternative is waiting for `demo-world` (I3-470).
   **Proposed: measure in the spike now.**

## Implementation notes (2026-12-14, I3-405)
- **`ViewCulling`** (`render.internal`) holds the frame's camera and a copy of the shadow box. gdx-gltf places its
  shadow camera only when the shadow pass begins (`DirectionalShadowLight.begin`), after the world pass has chosen
  what to draw, so `ViewCulling.shadow` places its own `OrthographicCamera` the same way (the light camera's viewport,
  near and far; its direction and centre; its last up vector, normalised as gdx-gltf does).
- **World pass:** each model's world sphere (already computed for its lights) is tested once for the view and once
  for the shadow box. Three lists replace the one provider list: scenes to update (drawn in either pass, or animated),
  shadow casters and scenes on screen. gdx-gltf's `SceneManager` updates, shadows and colours from one list, so the
  pass fills it with each list in turn: update, shadow pass, colour pass. Models off screen choose no lights and get
  no outline. Instanced entities are tested before they join their group, with the template's sphere.
- **Skinned** is worked out once per drawn instance (any skinned node part); such models are culled with twice their
  radius.
- **Wiring:** `EngineConfig.viewCulling` reaches the renderer through `EmberGame`'s renderer factory
  (`GdxRenderer.setViewCulling`). `DebugOverlay.recordFrame` takes the culled count as a seventh argument.
- **Spike S3-08 as the measuring scene:** after its persistence test it averages two seconds of the whole-sector view
  (8–10 s), then switches to the game camera (20 m from the start room, 55° down, `shadowDistance` 30 m instead of the
  spike's 120 m) and averages two more seconds. C toggles the view; `gradlew run -Ds308.noCulling=true` on desktop and
  `adb shell am start --ez noCulling true -n ...` on Android run with culling off.
- **Measured** (the same seed and sector; frame and engine times as the overlay and caption show them):

  | | Desktop (RTX 4070) | API 23 emulator | Phone (developer's) |
  |---|---|---|---|
  | Game camera, culling on: render calls (culled models) | 143 (259) | 143 (259) | 161 (246) |
  | Game camera, culling off: render calls | 534 | 534 | 534 |
  | Engine time, on / off | 0.47 / 1.23 ms | 3.5 / 8.4 ms | 15.1 / 16.3 ms |
  | Frame, on / off (2 s average) | 10.5 / 11.3 ms | 17.4 / 27.3 ms | 20.0 / 20.4 ms |
  | Whole-sector view, culling on: render calls | 532 | 532 | 532 |

  - The phone's count differs from desktop's because its screen is wider (2400 x 1080), so more is in view.
  - Screenshots: `F3-036-desktop-on.png` and `-off.png` (identical images), `F3-036-emulator-on.png` and `-off.png`,
    `F3-036-phone.png` and `F3-036-phone-off.png`.
  - **On the phone, culling cuts the draw calls but hardly the frame time** at this close view: 20.0 against 20.4 ms
    (50 fps). The phone is limited by the pixels filled (the floor, shadows and outlines cover the 2400 x 1080
    screen), not by draw calls; the whole-sector view, which fills fewer pixels, holds 60 fps. Fill cost is not in
    this task; it is noted for `demo-world` (I3-470), where a render scale below 1 on phones or a smaller shadow map
    are the likely answers.
  - The emulator's frame times vary from run to run (the whole-sector view, the same work either way, measured 17.8
    and 24.5 ms); the engine times are the steadier comparison.
- **Criterion 8:** `demo-arena` (34 render calls, 17 culled) and `demo-shaders` (122, 82 culled) were run on desktop
  and looked right in screenshots: no models missing at the screen's edges, shadows from off-screen pillars kept.
  They were not compared side by side with culling off.
- **Deviations:**
  - `ViewCulling.begin` takes only the camera; the shadow box is given separately (`shadow`) when the light casts,
    and "enabled" is a setter rather than a `begin` argument.
  - The spike's Android launcher has a `noCulling` intent extra (not in the spec), so the phone could be measured with
    culling off.
  - No `ModelTest` or `EngineConfigTest` exists; the new field is covered by `ComponentSchemaTest` and the flag by the
    runs above.
- **Tests:** `ViewCullingTest` (6: frustum sides, crossing planes, behind and beyond far, the skinned radius, the
  shadow box off screen and beyond its sides, culling off, the per-frame count, no allocation),
  `DebugOverlayTest` (a new test for the culled count), `ComponentSchemaTest` (the `cull` field). `gradlew check
  --continue` passed: 956 tests, 0 failures (`ParticlesAllocationTest`, which failed in the I3-400 run, passed in this
  one; it is flaky).

