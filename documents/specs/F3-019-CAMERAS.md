# F3-019 — Cameras: top-down rig, orbit rig, shake

- Status: Implemented (I3-190, 2026-12-06; approved under the developer's standing approval of 2026-12-04)
- Phase: 1
- Module / package: `ember-core` (`dev.ember3d.camera`, new; one addition to `dev.ember3d.input`); `demo-shaders`
- Depends on: F3-001 (`Transform`, interpolated world positions), F3-002 (pointer input), F3-004 (`Renderer.camera()`,
  phases), F3-014 (pixelate, for pixel snapping); Ember2D F-004 (the camera rig being redesigned)
- Tasks: I3-190

## Goal
Give games the cameras Phase 1 promises (ROADMAP: "the top-down rig (follow, look-ahead, shake), plus orbit for
viewing") as components on a camera entity, so no game or demo aims `renderer.camera()` by hand:
- **Top-down rig:** looks down at a target at a fixed angle, follows it with a dead zone and smoothing, looks ahead
  in the direction it moves or aims, stays inside bounds. This is the first game's camera (arena, twin-stick).
- **Orbit rig:** circles a target or point; drag to turn, pinch or scroll to zoom, optional slow auto-rotation. For
  viewers, editors and showcase demos.
- **Shake:** trauma-based, as Ember2D, now as smooth 3D offset plus roll.
- **Pixel snapping:** with the pixelate post effect on, the top-down and orbit rigs can move the camera in whole
  low-resolution pixels so the image stops shimmering when the camera pans (deferred to this task by F3-014 and
  F3-017).

## Scope
- **New package `ember.camera`** (`@PublicApi`):
  - `TopDownCamera` and `OrbitCamera`: components holding a rig's settings and runtime state.
  - `CameraShake`: a component for trauma shake on the same camera entity.
  - `TopDownCameraSystem` and `OrbitCameraSystem`: `LATE`-phase systems that compute the pose from their component
    and write the libGDX `PerspectiveCamera` they were given (the game passes `context.renderer().camera()`).
  - `package-info`.
- **Following:** the target's interpolated world position (`Transforms.getInterpolatedWorldPosition` with
  `Time.alpha()`), the same position models are drawn at, so the camera never jitters against its target. A dead or
  missing target leaves the focus where it is.
- **Top-down rig, per frame, in this order:**
  1. desired focus = target position + `focusOffset`;
  2. dead zone on X and Z (Ember2D's rule per axis);
  3. look-ahead: an offset in XZ towards `aim` when the game set one, else towards the target's velocity
     (measured from its interpolated positions), `lookAhead` metres at `lookAheadSpeed` and above, eased with its
     own smoothing;
  4. smoothing towards the result (exponential, frame-rate independent; 0 = instant);
  5. bounds: the focus is clamped to an XZ rectangle;
  6. the eye sits `distance` metres from the focus, `pitch` degrees above the horizon, turned `yaw` degrees around
     Y (yaw 0 looks along +Z, F3-001);
  7. pixel snap (below), then shake.
- **Orbit rig:** focus = target position + `focusOffset` (or `focus` as set when there is no target); yaw, pitch and
  distance ease towards their desired values; pitch and distance clamped. When `pointerInput` is on:
  - dragging one pointer turns it (`Input.dragDelta`);
  - pinching two fingers zooms (the ratio of their distance between frames);
  - the mouse wheel zooms (new `Input.scrolled()`, below);
  - `autoRotate` degrees per second turns it while nobody touches it, pausing `autoRotatePause` seconds after input.
- **Shake:** `CameraShake.addTrauma(amount)`; trauma decays by `decay` per second (scaled time); strength is
  trauma². The offset is smooth noise (sums of sines with fixed random phases per camera) at `frequency` Hz, at most
  `maxOffset` metres along the camera's right and up axes, and at most `maxRoll` degrees around its view direction.
  Ember2D used a new random offset each frame; smooth noise reads better in 3D and does not alias at high frame
  rates.
- **Pixel snap** (`pixelSnap` = window pixels per snapped pixel, the pixelate effect's `pixelSize`; 0 = off): the
  focus and eye move together so the focus point lands on whole steps of one snapped pixel along the camera's right
  and up axes. One step is `2 · distance · tan(fov / 2) · pixelSnap / windowHeight` metres. Everything at the focus
  distance then moves in whole pixels; nearer and farther things still move by fractions (perspective). Applied
  before shake, so a shaking camera still shimmers.
- **Several cameras:** each rig has `enabled`. Each system writes the camera for every enabled rig it processes, in
  family order, so with more than one enabled rig the last one wins and a dev-mode warning is logged once. Switching
  is done by toggling `enabled`.
- **`Input.scrolled()`** (new, `ember.input`): mouse-wheel steps this frame (positive = towards the user, as libGDX's
  `scrolled` amount Y); 0 on touch screens. `DefaultInput` sums the wheel events of a frame.
- **Rules:** `ARCHITECTURE.md` says `ember.camera` may use `ember.render` for its view. Ember2D's carried-over rule
  table has it the other way round (`render` may use `camera`, because Ember2D's renderer applied the rig). This task
  turns the table round to match `ARCHITECTURE.md`: `camera` may use `render` (and `collision` later); `render` may
  not use `camera`. In practice `ember.camera` uses neither: its systems take a libGDX `PerspectiveCamera`.
- **`demo-shaders`:** its hand-written orbit becomes an `OrbitCamera` (auto-rotate, drag, pinch, wheel); key `C`
  switches to a `TopDownCamera` following one of the pawns, which walks a loop over the island, with look-ahead;
  key `X` adds 0.5 trauma to the shake. With the pixelate preset on, both rigs snap to its pixel size. The caption
  shows the camera mode.
- **Data:** the four components are registered in the engine's component registry, so prefabs and the dev tools'
  inspector can set them (F3-003; Vector2, Vector3 and `Rectangle` fields).

## Non-goals
- **Camera collision** (the probe interface `ARCHITECTURE.md` mentions): Phase 5 with `kit.character`.
- **Blending between rigs, cut-scene framing, splines:** with dialogue in Phase 7.
- **Follow, first-person, side-view and RTS rigs:** their phases (5, 6, 9).
- **Orthographic cameras:** the renderer owns one `PerspectiveCamera`; an orthographic top-down view is not planned.
- **Sub-pixel compensation** for snapping (shifting the low-resolution image by the remainder): not now.
- **Bounds on the visible area** rather than on the focus point: under perspective the visible footprint is a
  trapezoid; clamping the focus is simple and predictable. A game wanting the edge of the view on the edge of the
  level sets bounds smaller than the level.

## User-facing behaviour
```java
// in Scene.enter: a camera entity with a top-down rig following the player
int camera = world().create();
TopDownCamera rig = world().add(camera, new TopDownCamera());
rig.target = new EntityRef(world(), player);
rig.lookAhead = 2f;
world().add(camera, new CameraShake());
world().addSystem(new TopDownCameraSystem(world(), context.renderer().camera(), context.time()));

// on a hit
world().get(camera, CameraShake.class).addTrauma(0.4f);
```
The same from a prefab:
```json
{ "components": {
    "TopDownCamera": { "distance": 16, "pitch": 60, "lookAhead": 2, "deadZone": [1, 0.5] },
    "CameraShake": { "maxOffset": 0.25 } } }
```

## API sketch
```java
package dev.ember3d.camera;

@PublicApi public final class TopDownCamera {
    public EntityRef target;                         // followed at its interpolated world position; null: game moves focus
    public final Vector3 focusOffset = new Vector3(); // added to the target position (aim at the chest: y = 1)
    public float distance = 14f;                     // metres from focus to eye
    public float pitch = 55f;                        // degrees above the horizon, 5..89
    public float yaw = 0f;                           // degrees around Y; 0 looks along +Z
    public float fieldOfView = 50f;                  // vertical, degrees
    public final Vector2 deadZone = new Vector2();   // x: width along world X, y: depth along world Z, metres
    public float smoothing = 8f;                     // per second; 0 follows instantly
    public float lookAhead = 0f;                     // metres at full speed
    public float lookAheadSpeed = 6f;                // target speed (m/s) giving the full look-ahead
    public float lookAheadSmoothing = 3f;            // per second
    public final Vector3 aim = new Vector3();        // XZ direction; when non-zero, look ahead along it instead
    public Rectangle bounds;                         // focus limits: x, y = world X, Z; null: none
    public float pixelSnap = 0f;                     // window pixels per snapped pixel; 0: off
    public boolean enabled = true;
    // runtime, readable: the focus point the camera looks at (set it to place the camera without a target)
    public final Vector3 focus = new Vector3();
}

@PublicApi public final class OrbitCamera {
    public EntityRef target;                         // null: orbit `focus`
    public final Vector3 focusOffset = new Vector3();
    public final Vector3 focus = new Vector3();
    public float yaw = 0f, pitch = 30f, distance = 12f;   // desired values; the camera eases to them
    public float minPitch = 5f, maxPitch = 85f, minDistance = 2f, maxDistance = 60f;
    public float fieldOfView = 50f;
    public float smoothing = 12f;                    // per second; 0: instant
    public boolean pointerInput = true;
    public float dragDegreesPerPixel = 0.3f;
    public float wheelZoom = 1.15f;                  // distance factor per wheel step
    public float autoRotate = 0f;                    // degrees per second
    public float autoRotatePause = 3f;               // seconds after input before auto-rotation resumes
    public float pixelSnap = 0f;
    public boolean enabled = true;
}

@PublicApi public final class CameraShake {
    public float maxOffset = 0.3f;                   // metres at full trauma
    public float maxRoll = 2f;                       // degrees at full trauma
    public float frequency = 12f;                    // Hz
    public float decay = 1.5f;                       // trauma lost per second (scaled time)
    public void addTrauma(float amount);             // total clamped to 0..1
    public float trauma();
}

@PublicApi public final class TopDownCameraSystem extends EntitySystem {   // Phase.LATE
    public TopDownCameraSystem(World world, PerspectiveCamera camera, Time time);
}
@PublicApi public final class OrbitCameraSystem extends EntitySystem {     // Phase.LATE
    public OrbitCameraSystem(World world, PerspectiveCamera camera, Time time, Input input);
}

package dev.ember3d.input;
public interface Input {
    /** Mouse-wheel steps this frame: positive towards the user (libGDX amountY); 0 on touch screens. */
    float scrolled();
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** one component, one system, one line of target; every other field has a default fit for a
  top-down arena (55° pitch, 14 m) or a model viewer (30°, 12 m).
- **Names:** common camera vocabulary: focus, yaw, pitch, distance, dead zone, look-ahead, trauma, field of view.
- **Units and conventions:** metres, seconds, degrees; Y up; yaw 0 looks along +Z (F3-001). Smoothing values are
  rates per second, as Ember2D.
- **Per-frame calls:** both systems run every frame; scratch vectors and quaternions are fields; no allocation, no
  boxing, no iterators. The shake noise is a few `MathUtils.sin` calls.
- **Cost:** constant time per rig.
- **Internal state:** the velocity estimate, eased values and noise phases are package-private; `focus` is public on
  purpose (read it for aiming; write it to place a camera without a target).
- **Misuse:**
  - pitch outside 5..89 or a non-positive distance or field of view: clamped, with a dev-mode warning once;
  - two enabled rigs: the last wins, dev-mode warning once;
  - forgetting the system: nothing moves (the inspector shows the component, as for any component).

## Data model
- The four components are registered in `ComponentRegistry`'s engine set (as `Transform` and `Model`), so prefabs,
  keep rules and the schema cover them. `target` is an entity reference (prefab name), as Ember2D's `CameraFollow`.
- No assets or save data. Runtime fields (`focus`, trauma) are not saved.

## Dependencies
- Engine: `ember.core` (`Time`, `Log`, `PublicApi`), `ember.ecs`, `ember.input`. libGDX math and `PerspectiveCamera`.
- No new libraries.

## Lifecycle/resource ownership
- Components and systems belong to the scene's world and go with it. The `PerspectiveCamera` stays the renderer's.
- The renderer still calls `camera.update()` at the start of `RENDER`; the systems update it too after writing, so
  pointer rays in `LATE` systems that run after them see the new pose.

## Error handling
- Misuse is clamped and warned (see "API review"). A target that died: the rig keeps its last focus.
- `NaN` in a component (from a bad prefab) is caught by the clamping of pitch and distance; position fields are the
  game's responsibility, as for `Transform`.

## Performance considerations
- A few dozen floating-point operations per rig per frame; no measurable cost. Checked by an allocation test
  (no allocation per frame after the first) like `TransformsTest`'s.

## Worked example
A twin-stick top-down camera that looks where the player aims, with bounds and pixel snapping:
```java
TopDownCamera rig = world().add(camera, new TopDownCamera());
rig.target = new EntityRef(world(), player);
rig.deadZone.set(1f, 0.6f);
rig.lookAhead = 2.5f;
rig.bounds = new Rectangle(-20f, -15f, 40f, 30f);     // X from -20 to 20, Z from -15 to 15
rig.pixelSnap = 4f;                                   // the pixelate effect's pixelSize
// each frame in the player's UPDATE system:
rig.aim.set(stick.x, 0f, stick.y);                    // zero when the stick rests: look-ahead follows movement
```

## Acceptance criteria
1. A top-down rig with no dead zone and no smoothing puts the camera at the exact pose (eye and direction) for its
   distance, pitch and yaw over a target; yaw 0 looks along +Z.
2. Dead zone: the focus does not move while the target stays inside it, and moves by exactly the overshoot outside.
3. Smoothing is frame-rate independent: 60 steps of 1/60 s and 30 steps of 1/30 s end within 1 cm of each other.
4. Look-ahead reaches `lookAhead` metres ahead of a target moving at `lookAheadSpeed`, follows `aim` when it is set,
   and returns to zero when the target stops.
5. Bounds clamp the focus.
6. Pixel snap: the focus's components along the camera's right and up axes are whole multiples of one snapped pixel.
7. Orbit: a drag of N pixels turns the desired yaw by N × `dragDegreesPerPixel`; pitch and distance stay inside
   their limits; wheel and pinch change the distance; auto-rotation pauses after input.
8. Shake: trauma decays, the offset is zero without trauma, stays within `maxOffset` and `maxRoll`, and changes
   smoothly (no jump bigger than the noise allows between frames 1/60 s apart).
9. No allocation per frame in either system after warm-up.
10. Architecture rules: `ember.camera` is a documented package; `render` no longer may use `camera`.
11. `demo-shaders` runs on desktop and the API 23 emulator with both rigs and shake; with pixelate on, panning the
    top-down camera shows steady pixels on the ground. Checked by running it (screenshots on the emulator).
12. `gradlew build :ember-android:lint --offline` passes.

## Tests
- `TopDownCameraTest`: criteria 1-6 with a world, a `TimeState` and a plain `PerspectiveCamera`.
- `OrbitCameraTest`: criterion 7 with a scripted `Input` (a small test double of the interface).
- `CameraShakeTest`: criterion 8.
- `CameraAllocationTest`: criterion 9.
- `DefaultInputTest`: `scrolled()` sums a frame's wheel events and resets the next frame.
- Architecture: the engine rules over the new package; the rule-table change.
- Prefab: `TopDownCamera` and `CameraShake` read from JSON (component schema test updated).
- Demo: `demo-shaders`' tests updated for the camera actions.

## Risks/open questions
1. **Components and systems, not a renderer-owned rig.** Ember2D's renderer owned one `CameraRig`. In 3D, different
   rigs have different settings, and components let prefabs and the inspector edit them. **Proposed: components on
   a camera entity, one system per rig type, the game adds the system.**
2. **Systems take a `PerspectiveCamera`,** not the `Renderer`, so `ember.camera` needs no engine package beyond
   `core`, `ecs` and `input`, and tests need no renderer. **Proposed: yes.**
3. **Bounds on the focus point** (see "Non-goals"). **Proposed: yes.**
4. **`Input.scrolled()`** is a small addition to the input interface for wheel zoom on desktop. Alternative: zoom
   only by pinch and by keys the game binds. **Proposed: add it.**
5. **Snapping only steadies the focus distance** under perspective. For the top-down camera most of the ground is
   near that distance, so the shimmer mostly goes. **Proposed: accept; sub-pixel compensation is a non-goal.**
6. **Turning the rule table round** (`camera` may use `render`, not the reverse) follows `ARCHITECTURE.md`; nothing
   in `render` uses `camera` today. **Proposed: yes.**

## Implementation notes (2026-12-06, I3-190)
- **Package and rules.** `dev.ember3d.camera` holds `TopDownCamera`, `OrbitCamera`, `CameraShake` (components,
  registered in `ComponentRegistry` after `Outline`), `TopDownCameraSystem` and `OrbitCameraSystem` (both `LATE`),
  and two package-private helpers: `CameraPose` (places a `PerspectiveCamera` from focus, yaw, pitch and distance,
  with pixel snap and shake) and `RigGuard` (the "more than one enabled rig" warning). The rule table now lets
  `camera` use `render` and `collision`; `render` may no longer use `camera`.
- **`Input.scrolled()`**: `GdxInputSource` sums the wheel's `amountY`; `DefaultInput` takes the sum in `beginFrame`
  and reports 0 while a UI has captured the pointer.
- **The demo.** `demo-shaders` no longer orbits its camera by hand. A camera entity carries both rigs and a
  `CameraShake`; C switches rigs, X adds 0.5 trauma, and both rigs snap to the pixelate effect's 5-pixel grid while
  it is on. The top-down rig follows a "walker" pawn that the demo drives round a lobed loop (radius 6 m, 14 s a lap).
- **Tests:** `TopDownCameraTest` (8), `OrbitCameraTest` (6), `CameraShakeTest` (3), `CameraAllocationTest` (zero
  bytes over 1,000 frames of the `LATE` phase after a warm-up that toggles both rigs), plus updates to
  `DefaultInputTest`, `PrefabLibraryTest`, `ComponentSchemaTest`, `EngineContextTest` and `ShadersDemoTest`.
  The tests load the libGDX natives because `PerspectiveCamera.update()` needs them.
- **Measured (dev build, debug overlay on):**

  | Where | Rig / preset | Frame time | Engine time (overlay) |
  |---|---|---|---|
  | Desktop, RTX 4070, OpenGL 3.3 | both rigs, pixelate | 5.5 ms (180 fps, the cap) | 0.31-0.39 ms |
  | `ember-api23` emulator, ES 3.1 | top-down, preset 5 | 26 ms (38 fps) | 2.4 ms |
  | Phone (Adreno 620, 2340×1080) | orbit after a drag, preset 4 | 21 ms (47 fps) | 14.9 ms |
  | Phone | top-down, pixelate | 16.7 ms (60 fps) | 15.8 ms |

  The phone numbers match F3-018's for the same presets (the presets with glow stay under 60 fps). Screenshots:
  `F3-019-desktop-orbit-pixelate.png`, `F3-019-desktop-topdown-pixelate.png`, `F3-019-emulator-topdown.png`,
  `F3-019-phone-orbit.png`. No camera warnings or errors in the desktop log or either device's logcat.
- **Deviations:**
  - The "more than one enabled rig" warning is logged once in every build, not only in dev mode: it costs one
    check per frame and the mistake is as real in a release build.
  - The demo gained a walker pawn so the top-down rig has something to follow; the spec only said "follows a
    target".
- **Not verified:** criterion 11's "steady pixels while panning" was judged from still screenshots only, not by
  watching the motion. On the phone, the key presses sent through adb (C, 2, X) opened the on-screen keyboard over
  the game, so the phone's top-down shots are not kept; the rig switch itself showed in the caption.
