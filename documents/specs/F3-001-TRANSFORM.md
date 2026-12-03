# F3-001 — 3D Transform and hierarchy

- Status: Implemented (2026-11-30; approved by the developer the same day with the proposed defaults: forward +Z,
  destroy cascades, setParent keeps world placement)
- Phase: 0
- Module / package: `ember-core` (`ember.ecs`)
- Depends on: carried-over `World`, `Phase`, `Time` (Ember2D F-002, F-003)
- Tasks: I3-010

## Goal
Give every entity a 3D position, rotation and scale, optional parent and child links, and smooth movement between
fixed steps, with an API that reads like other 3D engines and costs nothing extra per frame.

## Scope
- `Transform` becomes 3D: `Vector3` position, `Quaternion` rotation, `Vector3` scale, all in the parent's space.
- Interpolation between fixed steps (as Ember2D): position (lerp), rotation (slerp), scale (lerp).
- Parent and child links between entities, managed by a new `Transforms` service on the `World`
  (`world.transforms()`).
- World-space queries and setters (position, rotation, matrix), computed on demand.
- Render matrices: one interpolated world matrix per transform, computed once per frame at the start of the
  `RENDER` phase, parents before children.
- Destroying a parent destroys its children; removing a parent's `Transform` detaches its children.
- The carried-over `World`, the ECS tests and the ECS benchmark are adapted.

## Non-goals
- Rendering, cameras and models (Phase 1). This spec only provides the matrices they will read.
- JSON field kinds for `Vector3` and `Quaternion` (I3-030, `ember.data`). The test fixture `prefabs/hero.json` still
  has a 2D `scale`; I3-030 updates it.
- Dirty flags or a "static" flag to skip unchanged transforms. Added later only if the benchmark shows the need.
- Shear: a parent with non-uniform scale and a rotated child gives a world matrix that is not a pure
  translation-rotation-scale; world-space getters then return the closest decomposition (documented, not fixed).
- Multithreading. Transforms are used from the game thread only.

## User-facing behaviour
- **Coordinates:** Y up, right-handed (as libGDX and glTF), metres, angles in degrees. In local space an entity's
  **forward is `(0, 0, 1)`**, **up is `(0, 1, 0)`** and **right is `(-1, 0, 0)`**: in a right-handed frame, looking
  along +Z with Y up, the right-hand side is −X. This matches glTF, where a model's front faces +Z.
- **One rule for spaces:** everything on `Transform` is **local** (relative to the parent; for an entity without a
  parent that is world space). Everything on `world.transforms()` is **world space** or about the hierarchy.
- **Editing a transform:** systems write the public fields directly (`t.position.add(0, 0, 2)`), or use helpers that
  do real work (`setRotation(yaw, pitch, roll)`, `rotate(axis, degrees)`, `lookAt(x, y, z)`).
- **Interpolation:** before every fixed step the `World` copies each transform's position, rotation and scale to its
  previous state. Render code sees positions blended by `time.alpha()`, so movement is smooth at any frame rate.
  `teleport(...)` and `skipInterpolation()` prevent a visible slide after a jump.
- **Parenting:** `world.transforms().setParent(child, parent)` keeps the child where it is in the world by default;
  `setParent(child, parent, false)` keeps its local values instead. Parenting skips interpolation for that child
  for one step, so it does not slide.
- **Destroying** a parent destroys all its descendants (as Unity and Godot do). To keep a child, detach it first.
- **Removing** the `Transform` component from a parent detaches its children; they keep their world placement.
- **Render matrices** are ready for render systems in `RENDER`. Gameplay code in `FIXED`, `UPDATE` and `LATE` uses
  the on-demand world-space getters, which are always current.

## API sketch
```java
package dev.ember3d.ecs;

/**
 * Position, rotation and scale of an entity, relative to its parent (or to the world if it has none).
 * Y up, metres, degrees; forward is +Z. Registered in every World. Fields are public for speed and for
 * prefab data; the previous state and the render matrix are managed by the World.
 */
@PublicApi
public final class Transform {
    public final Vector3 position = new Vector3();
    public final Quaternion rotation = new Quaternion();       // identity
    public final Vector3 scale = new Vector3(1f, 1f, 1f);

    // ---- rotation helpers (local space) -------------------------------------------------------------
    /** Sets the rotation from Euler angles in degrees: yaw around Y, pitch around X, roll around Z (libGDX). */
    public Transform setRotation(float yaw, float pitch, float roll);
    /** Rotates by {@code degrees} around {@code axis}, given in this transform's local space. */
    public Transform rotate(Vector3 axis, float degrees);
    /** Turns so forward (+Z) points at a point in the parent's space, with +Y as up. No change if the
     *  point equals the position; uses +Z as up hint when looking straight up or down. */
    public Transform lookAt(float x, float y, float z);

    // ---- directions (local space, unit length) ------------------------------------------------------
    public Vector3 getForward(Vector3 out);   // rotation applied to (0, 0, 1)
    public Vector3 getUp(Vector3 out);        // rotation applied to (0, 1, 0)
    public Vector3 getRight(Vector3 out);     // rotation applied to (-1, 0, 0)

    // ---- interpolation -----------------------------------------------------------------------------
    /** Moves without interpolating across the jump (spawn, respawn, room change). */
    public Transform teleport(float x, float y, float z);
    public Transform teleport(Vector3 position);
    /** Copies position, rotation and scale to the previous state: no blending until the next step. */
    public Transform skipInterpolation();
    /** Local position blended between the previous and current step; writes into out and returns it. */
    public Vector3 getInterpolatedPosition(float alpha, Vector3 out);
    public Quaternion getInterpolatedRotation(float alpha, Quaternion out);
    public Vector3 getInterpolatedScale(float alpha, Vector3 out);

    // ---- read-only links and render matrix ------------------------------------------------------------
    /** The parent entity, or World.NONE. Change it with world.transforms().setParent(...). */
    public int getParent();
    /** Interpolated world matrix, computed at the start of RENDER each frame. Read-only: do not modify. */
    public Matrix4 renderMatrix();

    // package-private: previous position/rotation/scale, owner entity, firstChild/nextSibling/prevSibling
}

/** World-space queries and the parent/child hierarchy of one World's transforms. Get it with world.transforms(). */
@PublicApi
public final class Transforms {
    // ---- hierarchy ----------------------------------------------------------------------------------
    /** Parents child to parent, keeping the child's world placement. parent may be World.NONE (detach). */
    public void setParent(int child, int parent);
    /** keepWorld false keeps the local values instead (the child jumps with its new parent). */
    public void setParent(int child, int parent, boolean keepWorld);
    public void clearParent(int child);                       // setParent(child, World.NONE)
    public int getParent(int entity);                         // World.NONE if none
    /** Adds the direct children to out, in the order they were parented. */
    public void getChildren(int entity, IntArray out);
    public int getChildCount(int entity);
    public boolean isAncestor(int ancestor, int entity);

    // ---- world space, current step (on demand, cost grows with hierarchy depth) ------------------------
    public Vector3 getWorldPosition(int entity, Vector3 out);
    public Quaternion getWorldRotation(int entity, Quaternion out);
    public Matrix4 getWorldMatrix(int entity, Matrix4 out);
    public Vector3 getWorldForward(int entity, Vector3 out);
    public void setWorldPosition(int entity, float x, float y, float z);
    public void setWorldRotation(int entity, Quaternion rotation);
    /** Turns the entity so its forward points at a world-space point. */
    public void lookAt(int entity, float x, float y, float z);

    // ---- world space, blended (for LATE systems such as cameras) ---------------------------------------
    public Vector3 getInterpolatedWorldPosition(int entity, float alpha, Vector3 out);
    public Matrix4 getInterpolatedWorldMatrix(int entity, float alpha, Matrix4 out);
}

// World gains:
public Transforms transforms();
// runPhase(RENDER, time) computes every render matrix with time.alpha() before RENDER systems run.
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** `Transform t = world.add(e, Transform.class); t.position.set(2, 0, 5); t.setRotation(90, 0, 0);`
  Parenting is one call; everything else is optional.
- **Names:** `position`, `rotation`, `scale`, `lookAt`, `rotate`, `teleport`, `getForward`, `setParent`,
  `getChildren`, `getWorldPosition`, as in Unity, Godot and libGDX. `get`/`set` are constant time except the
  world-space ones, whose Javadoc states "cost grows with hierarchy depth".
- **Units and conventions:** Y up, right-handed, metres, degrees; forward +Z. Stated in the class Javadoc and the
  Phase 0 guide chapter.
- **Per-frame calls:** every method above may be called every frame. None allocates: results go into `out`
  parameters; the `Transforms` service uses its own scratch objects (game thread only); the render-matrix pass uses
  a preallocated `IntArray` stack.
- **Cost:** field access O(1); world-space getters and setters O(depth); `getChildren` O(children); the render pass
  O(transforms) once per frame; `setParent` O(depth) for the cycle check.
- **Internal state:** previous state and child links are package-private; the parent changes only through
  `setParent`; `renderMatrix()` returns the internal matrix, documented read-only (the render path reads it
  without a copy). Writing to `position`, `rotation` and `scale` is the intended way to move.
- **Misuse and messages:**
  - parenting an entity to itself or to its own descendant: `IllegalArgumentException("setParent(entity 7#0,
    entity 9#0) would make a cycle: entity 9#0 is a descendant of entity 7#0")`;
  - parenting to a dead entity or one without a `Transform`: `IllegalArgumentException` naming the entity and the
    missing component, with "add a Transform first";
  - adding the same `Transform` instance to two entities: `IllegalArgumentException("This Transform already
    belongs to entity 3#1; create a new Transform")`;
  - a non-normalised rotation (for example after writing `rotation.x` by hand): normalised in the render pass;
    dev mode logs once which entity had it.

## Data model
- `Transform` (component): `position`, `rotation`, `scale` (public); `previousPosition`, `previousRotation`,
  `previousScale`, `owner` (entity handle), `parent`, `firstChild`, `lastChild`, `nextSibling`, `prevSibling` (entity
  handles, package-private); `renderMatrix` (private `Matrix4`).
- Child links are an intrusive doubly linked list inside the transforms, so parenting allocates nothing and keeps
  the parenting order.
- `Transforms` (service, one per `World`): scratch `Vector3`, `Quaternion`, `Matrix4` objects and the traversal
  stack. No per-entity storage of its own.
- Prefab data (I3-030) sees only `position`, `rotation` (as Euler degrees in JSON) and `scale`.

## Dependencies
`ember.core` (`Phase`, `Time`, `Log`, `PublicApi`); libGDX `Vector3`, `Quaternion`, `Matrix4`, `IntArray`. No new
library.

## Lifecycle/resource ownership
- The `World` owns the hierarchy. `Transforms` lives as long as its `World`; `World.clear()` resets it.
- **Add:** adding a `Transform` sets its owner. Replacing an entity's `Transform` with a new instance moves the parent
  and child links to the new instance.
- **Remove:** removing an entity's `Transform` first detaches its children (each keeps its world placement and skips
  interpolation once) and detaches the entity from its parent.
- **Destroy:** destroying an entity destroys its descendants, deepest first, in the same apply step (immediately, or
  after the running system when queued). Families see each destroy.
- **Interpolation:** previous state is stored before every `FIXED` step (several times per frame when the loop
  catches up). The render pass runs at the start of `RENDER`.

## Error handling
- Errors name the entities with `World.describe` (`entity 7#0`) and say what to do (examples in the API review).
- Calls on dead entities: getters return `out` unchanged and log once in dev mode (as `World.get` does); setters and
  `setParent` throw `IllegalArgumentException`.
- `getWorld*` on an entity without a `Transform` throws `IllegalArgumentException` naming the entity.

## Performance considerations
- **Render pass:** one `Matrix4.set(translation, rotation, scale)` per transform plus one matrix multiply per child.
  No allocation.
- **Benchmark:** the carried-over ECS benchmark (`gradlew :ember-core:benchmarkEcs`) moves to 3D and adds the
  render pass with 5,000 transforms, 1,000 of them children up to 4 levels deep. Target on the developer's desktop:
  the render pass under 1 ms per frame, and the whole benchmark frame within Ember2D F-003's recorded budget.
  The result is recorded in this spec. The API 23 emulator is measured with the empty scene (I3-090), when the
  Android launcher exists.

### Benchmark results
`gradlew :ember-core:benchmarkEcs`: 5,000 entities (3,750 short-lived movers, 250 moving roots each with a chain of
4 children), 3 systems, the render-matrix pass at every `RENDER`; 2,000 warm-up and 6,000 measured frames.

| Date | Machine | Mean frame | Median | p99 | Max | Render pass alone (median / p99) |
| --- | --- | --- | --- | --- | --- | --- |
| 2026-11-30 | Developer desktop, Windows 11, Temurin 21.0.4 | 0.287 ms | 0.275 ms | 0.418 ms | 0.622 ms | 0.102 ms / 0.235 ms |

Ember2D's 2D benchmark on the same machine (Ember2D F-003, 2026-11-26) had a mean of 0.192–0.244 ms without a
render pass. The 3D frame is under 2% of the 16.7 ms budget at 60 fps, and the render pass is well under the 1 ms
target, so no "static" flag is needed now.
- **Allocation:** a desktop test runs the render pass, the world-space getters and `setParent` for 1,000 frames
  after warm-up and asserts zero bytes allocated on the test thread (`TEST_PLAN.md`).

## Worked example
```java
World world = new World(true);
Transforms transforms = world.transforms();

// A tank with a turret that aims at the player.
int tank = world.create();
Transform body = world.add(tank, Transform.class);
body.position.set(4, 0, 10);
body.setRotation(90, 0, 0);                 // yaw 90: forward now points along +X

int turret = world.create();
world.add(turret, Transform.class).position.set(0, 1.2f, 0);  // local: on top of the body
transforms.setParent(turret, tank, false);  // keep the local offset

// Every fixed step:
body.position.mulAdd(body.getForward(tmp), speed * delta);    // drive forward
transforms.lookAt(turret, player.x, 1.2f, player.z);          // aim in world space

// In a LATE camera system:
transforms.getInterpolatedWorldPosition(tank, time.alpha(), cameraTarget);

// In a RENDER system: turret's renderMatrix() already includes the tank's blended movement.
modelInstance.transform.set(world.get(turret, Transform.class).renderMatrix());

// Respawn without a visible slide:
body.teleport(0, 0, 0);
world.destroy(tank);                        // also destroys the turret
```

## Acceptance criteria
1. `Transform` has 3D `position`, `rotation` (quaternion) and `scale`; the helpers behave as in the API sketch,
   including the axis conventions (yaw 90 turns forward from +Z to +X).
2. The `World` stores previous position, rotation and scale before every `FIXED` step; interpolation follows lerp,
   slerp and lerp; `teleport` and `skipInterpolation` stop blending.
3. `setParent` keeps the world placement by default, keeps local values with `keepWorld = false`, rejects cycles,
   dead entities and entities without a `Transform`, and keeps parenting order.
4. Destroying a parent destroys its descendants, immediately or after the running system; removing a parent's
   `Transform` detaches its children at their world placement.
5. Render matrices at the start of `RENDER` equal `parentRender × interpolatedLocal`, parents before children, for
   any creation order.
6. World-space getters equal the render matrix at alpha 1; setters round-trip within 1e-5.
7. No allocation in the calls listed under "Per-frame calls" after warm-up.
8. All carried-over tests pass, adapted where they used the 2D `Transform` (listed in the report); architecture
   rules pass; `gradlew build` passes. The benchmark is run and its numbers recorded here.

## Tests
- **`TransformTest`** (unit): Euler setter and conventions; `rotate`; `lookAt` (normal, same point, straight up);
  directions; interpolation formulas; `teleport`; `skipInterpolation`.
- **`TransformsTest`** (unit): parenting with and without `keepWorld`; cycle, self, dead and missing-transform
  errors with their messages; children order; `isAncestor`; world getters and setters through a 3-level chain with
  rotation and uniform scale; world `lookAt`; dead-entity behaviour.
- **`WorldTest` / `EntitySystemTest`** (adapted): previous state stored at `FIXED` (now 3D); destroy cascade,
  immediate and queued from a system; removing a parent's `Transform`; replacing a `Transform`; one instance on two
  entities; `clear()` resets the hierarchy.
- **Render pass test:** children created before parents, deep chains, alpha 0, 0.5 and 1; matrices checked against
  hand-computed ones within 1e-5.
- **`TransformAllocationTest`** (desktop only, uses the JVM's per-thread allocation counter in test code).
- **Benchmark:** `EcsBenchmark` moved to 3D with the hierarchy and render pass.

## Risks/open questions
1. **Right is −X.** A right-handed, Y-up, +Z-forward frame puts "right" on −X. This is correct and matches glTF and
   Unity's front direction, but Unity is left-handed (right is +X there). The guide chapter shows a picture; the
   alternative is forward −Z (Godot's and libGDX cameras' convention), which makes right +X but turns glTF models to
   face away. **Proposed: forward +Z.** Please confirm.
2. **Destroying a parent destroys its children.** Proposed because it matches Unity and Godot and avoids orphan
   props; the alternative is to detach them. Please confirm.
3. **`setParent` keeps the world placement by default.** Matches Unity's and Godot's defaults. Please confirm.
4. **Public fields vs. setters.** Public fields (as Ember2D) are fastest and easiest; they rule out dirty flags, so
   every transform's render matrix is recomputed each frame. The benchmark decides whether a later "static" flag is
   needed.
5. **Render matrices once per frame at `RENDER`.** Gameplay that needs world positions earlier uses the on-demand
   getters (O(depth)). Fine for the expected depths (under 6).
