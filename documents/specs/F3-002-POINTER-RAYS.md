# F3-002 — Pointer rays

- Status: Implemented (2026-11-30; approved by the developer the same day with the proposed defaults: remove
  pointerWorld, throw without a camera, dragDelta in pixels)
- Phase: 0
- Module / package: `ember-core` (`ember.input`, `ember.input.internal`)
- Depends on: carried-over input (Ember2D F-005, F-022); F3-001 conventions (Y up, metres)
- Tasks: I3-020

## Goal
Turn a mouse or finger position into a 3D ray from the camera, and make the most common use, aiming at a point on
the floor in a top-down game, a single call.

## Scope
- `Input` gains `pointerRay(out)` and `pointerRay(pointer, out)`: a ray in world space through the mouse or a finger.
- `Input` gains `pointerOnPlane(planeY, out)` and `pointerOnPlane(pointer, planeY, out)`: where that ray meets the
  horizontal plane at height `planeY` (top-down aiming, placing buildings, tapping to move).
- The 2D `pointerWorld(out)` and `pointerWorld(pointer, out)` are removed; they have no meaning in 3D.
- `dragDelta(out)` becomes window pixels (x right, y down), the same with or without a camera.
- The internal `ScreenToWorld` hook is replaced by `PointerRays`, which the composition root (I3-040) sets from the
  active camera. A ready implementation, `CameraPointerRays`, wraps any libGDX `Camera` (perspective or
  orthographic).
- Touch controls, actions, axes, contexts, gestures and rebinding are unchanged.

## Non-goals
- Picking entities or models (Phase 1, "picking with rays", which uses these rays).
- Choosing which camera is active, and split screen or several viewports. The composition root sets one provider;
  a later spec may set one per viewport.
- Dragging on a plane (for RTS camera panning): Phase 1 camera rigs add it if they need it, from `pointerOnPlane`.
- Deciding whether a touch is "on the UI" or "on the world". The carried-over capture rules for touch controls stay
  as they are.

## User-facing behaviour
- **Coordinates:** screen positions stay libGDX window pixels with y down. Rays are in world space (F3-001: Y up,
  metres) and their direction has length 1.
- **Perspective cameras:** the ray starts on the near plane under the pointer and points away from the camera.
  **Orthographic cameras:** every ray has the camera's direction, starting under the pointer.
- **`pointerOnPlane`** returns `true` and writes the hit point when the ray meets the plane in front of its origin.
  It returns `false` and leaves `out` unchanged when the ray is parallel to the plane or points away from it (for
  example, a camera below the floor).
- **Without a camera** (before the composition root sets one) `pointerRay` and `pointerOnPlane` throw
  `IllegalStateException` with a message that says what to do.
- **Pointer indexes:** `0..maxPointers()-1` as before; pointer 0 is also the mouse on desktop. The no-index forms use
  the mouse position (pointer 0's last position on phones).
- **Frame view:** like other pointer queries, read them in `INPUT`, `UPDATE` or `LATE`. Fixed-step code stores the
  result in a component in `UPDATE`.

## API sketch
```java
// dev.ember3d.input.Input (public) ---------------------------------------------------------------
/** A world-space ray through the mouse (pointer 0 on phones); direction has length 1. Returns out.
 *  @throws IllegalStateException if no camera is set yet */
Ray pointerRay(Ray out);

/** A world-space ray through a touch pointer's last position. Returns out.
 *  @throws IllegalArgumentException if the pointer index is out of range
 *  @throws IllegalStateException if no camera is set yet */
Ray pointerRay(int pointer, Ray out);

/** Where the mouse ray meets the horizontal plane y = planeY. True and out set on a hit; false and out unchanged
 *  when the ray is parallel to the plane or points away from it. */
boolean pointerOnPlane(float planeY, Vector3 out);

/** As above, for a touch pointer. */
boolean pointerOnPlane(int pointer, float planeY, Vector3 out);

/** Window pixels moved this frame by the lowest-numbered dragging finger (x right, y down); zero when nothing
 *  drags. */
Vector2 dragDelta(Vector2 out);

// removed: Vector2 pointerWorld(Vector2 out); Vector2 pointerWorld(int pointer, Vector2 out);

// dev.ember3d.input.internal (engine side) ---------------------------------------------------------
/** Turns a window pixel (y down) into a world-space ray; set by the composition root from the camera. */
@FunctionalInterface
public interface PointerRays {
    Ray pickRay(float screenX, float screenY, Ray out);
}

/** PointerRays for a libGDX Camera and a viewport in window pixels (default: the whole window). */
public final class CameraPointerRays implements PointerRays {
    public CameraPointerRays(Camera camera);
    /** The viewport in window pixels, y down from the top-left corner; width 0 means the whole window. */
    public CameraPointerRays setViewport(int x, int y, int width, int height);
    public Camera camera();
    public CameraPointerRays setCamera(Camera camera);
    @Override public Ray pickRay(float screenX, float screenY, Ray out);
}

// DefaultInput: setScreenToWorld(ScreenToWorld) is replaced by
public void setPointerRays(PointerRays rays);   // null: no camera
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** aiming in a top-down shooter is one call in `UPDATE`:
  `if (input.pointerOnPlane(1.2f, aim)) { weapon.target.set(aim); }`. A general ray for picking is
  `input.pointerRay(ray)`.
- **Names:** `pointerRay` (as libGDX's `getPickRay` and Unity's `ScreenPointToRay`, using Ember's `pointer` prefix
  like `pointerDown` and `pointerScreen`); `pointerOnPlane` says what it returns; `planeY` says which plane.
- **Units and conventions:** window pixels y down in, world metres out, Y up; ray direction normalised.
- **Per-frame calls:** all four queries and `dragDelta` are per-frame calls. None allocates: results go into `out`;
  `CameraPointerRays` uses libGDX's `Camera.getPickRay`, which writes into the camera's own ray, then copies it.
- **Cost:** constant time: two unprojections (two 4×4 matrix-vector products) and, for the plane, one division.
- **Internal state:** nothing mutable is handed out; the camera's internal ray is copied into `out`.
- **Misuse and messages:**
  - no camera: `IllegalStateException("pointerRay() needs a camera. The engine sets it from the active scene's
    camera (F3-004); in tests call DefaultInput.setPointerRays(new CameraPointerRays(camera))")`;
  - bad pointer index: the carried-over message (`Pointer index must be 0..4 (was 5)`);
  - aiming at a plane the camera cannot see: `false`, so the caller keeps its last aim instead of jumping to
    infinity.

## Data model
- `DefaultInput` holds one `PointerRays` (or null) instead of one `ScreenToWorld`, plus a scratch `Ray` for
  `pointerOnPlane`.
- `CameraPointerRays` holds the camera and a viewport rectangle (four ints; width 0 means "whole window").
- No saved or JSON data changes.

## Dependencies
libGDX `Ray`, `Vector3`, `Camera` (core). `Gdx.graphics` only in `CameraPointerRays` when the viewport is the whole
window. No new library.

## Lifecycle/resource ownership
- The composition root creates one `CameraPointerRays` per active camera and calls `setPointerRays` when the
  scene or camera changes (F3-004). Until then the provider is null.
- `CameraPointerRays` does not own the camera; the caller keeps updating it (`camera.update()`). Rays use the
  camera's matrices as of the last `update()`.

## Error handling
- No provider: `IllegalStateException` (message above).
- Pointer index out of range: `IllegalArgumentException` (carried over).
- A provider that returns a zero direction (a broken camera): `pointerOnPlane` returns `false`.

## Performance considerations
Constant time and no allocation; checked by adding `pointerRay` and `pointerOnPlane` to the carried-over
`steadyStateFramesDoNotAllocate` test in `DefaultInputTest`. No budget beyond that: a few hundred floating-point
operations per call.

## Worked example
```java
// Top-down shooter, in an UPDATE system: aim at the floor under the mouse or the right-hand finger.
private final Vector3 aim = new Vector3();

protected void process(int player, float delta) {
    if (input.pointerOnPlane(GUN_HEIGHT, aim)) {
        world().transforms().lookAt(player, aim.x, GUN_HEIGHT, aim.z);
    }
}

// Tap to move (phones): where the first finger touched the floor.
if (input.pointerJustDown(0) && input.pointerOnPlane(0, 0f, target)) {
    agent.destination.set(target);
}

// Picking (Phase 1): a general ray.
input.pointerRay(ray);

// Composition root (F3-004), when the scene's camera changes:
defaultInput.setPointerRays(new CameraPointerRays(scene.camera()));
```

## Acceptance criteria
1. `pointerRay` and `pointerRay(pointer)` return the provider's ray for the mouse and finger positions; their
   direction has length 1.
2. `pointerOnPlane` hits the right point for a perspective and an orthographic camera looking down at an angle;
   returns `false` with `out` unchanged for a parallel ray and for a plane behind the ray.
3. Without a provider both throw `IllegalStateException` with the message above; bad pointer indexes throw as before.
4. `CameraPointerRays` matches libGDX's `Camera.getPickRay` for the whole window and for a sub-viewport; the
   centre pixel of a perspective camera gives the camera's direction.
5. `dragDelta` returns window pixels, y down.
6. `pointerWorld` and `ScreenToWorld` are gone; all carried-over input tests pass, adapted where they used them
   (listed in the report). No allocation in the steady-state frame test. `gradlew build` passes.

## Tests
- **`DefaultInputTest`** (adapted): `pointerPositions` uses rays from a fake provider; no-provider message;
  `steadyStateFramesDoNotAllocate` also calls `pointerRay` and `pointerOnPlane`.
- **`TouchInputTest`** (adapted): finger rays by index; `dragDelta` in pixels; bad index for `pointerRay`.
- **`PointerOnPlaneTest`** (new): perspective and orthographic cameras at 45° above the floor; parallel ray; plane
  behind; plane above the camera seen from below; a non-zero `planeY`.
- **`CameraPointerRaysTest`** (new, headless): centre and corner pixels against `Camera.getPickRay`, a sub-viewport,
  normalised direction, switching cameras.

## Implementation notes (2026-11-30)
- **Own unprojection instead of `Camera.getPickRay`.** libGDX's `getPickRay` reads `Gdx.graphics.getHeight()` and
  takes the viewport from the bottom-left corner. `CameraPointerRays` unprojects through the camera's
  `invProjectionView` itself (the same maths: near plane at NDC z −1, far at +1), so a viewport given from the
  top-left works and the class needs `Gdx.graphics` only for the whole-window default. The tests check every ray
  by projecting points along it back through `camera.combined` to the original pixel.
- **`Camera.update()` uses libGDX natives,** so `CameraPointerRaysTest` loads them (`GdxNativesLoader.load()`); the
  pointer-ray code itself is plain Java.

## Risks/open questions
1. **Removing `pointerWorld`.** It has no single meaning in 3D. `pointerOnPlane(0f, out)` replaces the common use
   (the point on the floor). **Proposed: remove it.** Please confirm.
2. **No camera throws.** The alternative is a silent default ray, which hides a missing camera. **Proposed: throw.**
3. **High-density screens:** on desktop with HDPI, libGDX's pointer coordinates and the viewport size must use the
   same units. `CameraPointerRays` uses `Gdx.graphics.getWidth/getHeight` (the same logical size the input events
   use, in libGDX's default HDPI mode); the launcher spec (F3-005) fixes the HDPI mode and checks it on a high-DPI
   monitor.
4. **`dragDelta` changes meaning** (world units → pixels). Nothing in Ember3D uses it yet; camera rigs that pan on
   the floor will use `pointerOnPlane`.
