# F3-023 — Planar collision

- Status: Implemented (I3-300, 2026-12-06; approved under the developer's standing approval of 2026-12-04, open
  questions taken as proposed)
- Phase: 2
- Module / package: `ember-core`, `dev.ember3d.collision` (new); `ember.data` (registration), `ember.scene3d`
  (level `collider` property), `ember-devtools` (debug drawing)
- Depends on: ADR3-005 (planar collision first), F3-001 (Transform), F3-003 (data layer), F3-021 (level loading);
  spike S3-07 (the prototype and its numbers)
- Tasks: I3-300

## Goal
Collision for games on flat floors, on the XZ plane: walls and props that block, movers that slide along them,
triggers, and the queries projectiles, aiming and AI need (rays, circle casts, overlaps). Pure Java,
deterministic at the fixed step, no allocation per call. Ember2D's `ember.collision` is the model (a `Collision`
service, `Collider` components, a fixed-step system, queued trigger events), with 3D positions and planar shapes.

Later genres that use it: any top-down or isometric game (RPG towns, RTS units, tower defence), cheap queries in
physics games (ADR3-005).

## Scope
- **Shapes** (`Collider.shape`), on XZ, placed by the entity's world position and turned by its world yaw:
  - `CIRCLE` (`radius`);
  - `BOX` (`halfX`, `halfZ`; turns with the entity, so rotated boxes come free);
  - `POLYGON` (`points`: a convex polygon, x, z pairs, counter-clockwise or clockwise).

  The entity's world scale on X and Z scales boxes and polygons; circles take the larger of the two. `offsetX`,
  `offsetZ` move the shape in the entity's local frame.
- **Height range:** `minY`, `maxY` (default 0 to 2 m) above the entity's world Y. Moves and queries pass a height, or
  a range, and only meet shapes whose range covers it, so a low wall (0 to 0.8) blocks walking but not a shot at 1 m.
- **Layers:** `layer` (0–31) and `mask` (the layers it meets). Two colliders interact when each one's mask has the
  other's layer. Queries take a mask.
- **Movers:** entities with a `Mover` component as well as a `Collider` are moved through
  `Collision.move(entity, dx, dz)`.
  - Only circle colliders can move this way; other shapes are moved by setting their `Transform` (teleport).
  - The move slides along whatever blocks it.
  - Movers are blocked by non-trigger colliders that are not movers, as in Ember2D: movers never block each other.
    Crowd separation is the AI's work (F3-030).
  - `Mover` keeps the result of the last move (hit, the entity hit, the normal).
- **Triggers:** `Collider.trigger` never blocks. Each fixed step, `CollisionSystem` finds the non-trigger colliders
  inside each trigger and queues `TriggerEntered` and `TriggerExited` events (entering and leaving, once each).
- **Broad phase:** a uniform grid (default cell 2 m, `setCellSize`) of collider bounds. Moves update the grid at
  once. `CollisionSystem` re-syncs colliders that were created, destroyed, moved or changed outside `move`, once per
  step.
- **Queries** (all with a mask and a height; results reused, no allocation):
  - `raycast(x, z, dirX, dirZ, maxDistance, y, mask, hit)`: the first shape along a ray on the plane;
  - `circleCast(..., radius, ...)`: the same for a moving circle (projectiles with a size);
  - `overlapCircle(x, z, radius, y, mask, out)`, `overlapPoint(x, z, y, mask, out)`: entities in an area;
  - `overlaps(a, b)`: whether two colliders overlap now.

  A ray or cast that starts inside a shape hits it at distance 0. Triggers are skipped unless the query's
  `includeTriggers` flag is set (`QueryFlags`).
- **Levels:** the glTF node property `collider` (`"box"`, `"circle"`; F3-021 kept it for this) gives the node's
  entity a `Collider` from its mesh bounds: a box of the bounds' X and Z, or a circle of their larger half. The height
  range is the bounds' Y range. `"Collider.layer": 2` and other `Collider.` fields set the rest. Nodes without a mesh
  get a 1 m box.
- **Data:** `Collider` and `Mover` are registered components, usable in prefabs:
  `"Collider": { "shape": "CIRCLE", "radius": 0.4, "layer": 1 }`.
- **Debug drawing:** the dev tools' Debug draw panel gets a "Colliders" option. It draws every collider's outline at
  its lower height, with triggers in another colour, through `Collision.outline(world, entity, out)`, which
  `ember-devtools` calls. `ember.collision` does not use `ember.debug` (dependency rule 3).

## Non-goals
- 3D physics, bodies, gravity, joints, slopes and steps (Phase 5, `ember-bullet`).
- Concave polygons (build them from several colliders on child entities).
- Moving boxes or polygons through `move` (teleport them; movers are circles).
- Continuous collision between two movers.
- Navigation grids (F3-025 builds them from collision).

## User-facing behaviour
```java
Collision collision = new Collision(world(), context.events());
world().addSystem(new CollisionSystem(world(), collision));   // after the game's movement systems

int wall = world().create();
world().add(wall, new Transform()).position.set(0f, 0f, 5f);
Collider box = world().add(wall, new Collider());
box.shape = Collider.Shape.BOX;
box.halfX = 4f;
box.halfZ = 0.25f;

int player = ...;   // Transform, Collider (CIRCLE, radius 0.4), Mover
MoveResult r = collision.move(player, input.x * speed * delta, input.z * speed * delta);   // slides along the wall

RayHit hit = new RayHit();
if (collision.raycast(x, z, dirX, dirZ, 30f, 1f, Layers.WALLS | Layers.ENEMIES, hit)) {
    // hit.entity, hit.distance, hit.x, hit.z, hit.normalX, hit.normalZ
}
```

## API sketch
```java
@PublicApi public final class Collider {          // component
    public enum Shape { CIRCLE, BOX, POLYGON }
    public Shape shape = Shape.CIRCLE;
    public float radius = 0.5f;
    public float halfX = 0.5f, halfZ = 0.5f;
    public float[] points;                          // POLYGON: x0, z0, x1, z1, ... (convex)
    public float offsetX, offsetZ;
    public float minY = 0f, maxY = 2f;              // above the entity's world Y
    public int layer;                               // 0-31
    public int mask = ~0;
    public boolean trigger;
}
@PublicApi public final class Mover {             // component: moved through Collision.move; the last move's result
    public boolean hit; public int hitEntity = World.NONE; public float normalX, normalZ;
}
@PublicApi public final class Collision {
    public Collision(World world, EventBus events);
    public void setCellSize(float metres);
    public MoveResult move(int mover, float dx, float dz);                 // slide; result reused
    public boolean raycast(float x, float z, float dirX, float dirZ, float maxDistance, float y, int mask, RayHit out);
    public boolean circleCast(float x, float z, float dirX, float dirZ, float maxDistance, float radius, float y,
                              int mask, RayHit out);
    public int overlapCircle(float x, float z, float radius, float y, int mask, IntArray out);   // returns out.size
    public int overlapPoint(float x, float z, float y, int mask, IntArray out);
    public boolean overlaps(int a, int b);
    public int inside(int trigger, IntArray out);                         // what a trigger holds now
    public void setQueryTriggers(boolean include);                        // queries see triggers (default false)
    public static FloatArray outline(World world, int entity, FloatArray out);   // the shape's world XZ outline
    public void step();                                                   // CollisionSystem calls it
}
@PublicApi public final class MoveResult { public boolean hit; public int entity; public float normalX, normalZ;
    public float movedX, movedZ; }
@PublicApi public final class RayHit { public int entity; public float distance, x, z, normalX, normalZ; }
@PublicApi public record TriggerEntered(int trigger, int entity) { }
@PublicApi public record TriggerExited(int trigger, int entity) { }
@PublicApi public final class CollisionSystem extends EntitySystem {   // FIXED; re-syncs, then triggers
    public CollisionSystem(World world, Collision collision);
}
```
`setQueryTriggers` replaces the `QueryFlags` named in "Scope": one setting, not a flags type.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:**
  - create `Collision` and `CollisionSystem`;
  - add `Collider`s; add `Mover` to what moves;
  - call `move` from movement code.

  Every field has a default (a 0.5 m circle, 2 m tall, layer 0, meets everything).
- **Names:** `Collider`, `move`, `raycast`, `circleCast`, `overlap*`, triggers entered/exited (Ember2D's names).
- **Units and conventions:** metres; XZ plane; Y up; height ranges above the entity's world Y; yaw from the world
  rotation. Directions need not be unit length (normalised inside; zero length returns no hit).
- **Per-frame calls:** `move`, the casts and the overlaps allocate nothing; results go into reused or caller-given
  objects. `step` allocates nothing in steady state (trigger sets are pooled).
- **Cost:** the queries cost the grid cells crossed times the colliders in them; `overlap*` and `inside` fill
  `IntArray`s. The cost is stated in the Javadoc.
- **Internal state:** `MoveResult` is reused; it is valid until the next move, as Ember2D's. Shapes are read from
  the component every call; changing a field takes effect at the next `step` or move.
- **Misuse:**
  - `move` on an entity without `Collider` and `Mover` throws `IllegalArgumentException` (naming the entity).
  - `move` on a non-circle mover throws with the shape.
  - A polygon with fewer than 3 points, or one that is not convex, is reported once per entity by `step` and
    ignored.
  - A layer outside 0–31, a negative size, or `maxY` below `minY` is reported the same way (logged once, the
    collider ignored); nothing throws inside `step`.

## Data model
- `Collider`: shape enum by name, floats, `float[]` points, layer, mask, trigger. `Mover`: no data fields read from
  prefabs (its fields are results).
- Level node: `collider` = `"box"` | `"circle"`, plus `Collider.<field>` overrides (F3-021 rules).

## Dependencies
`ember.core`, `ember.ecs`, `ember.event` (rule 3). `ember.data` registers the components (rule 4). `ember.scene3d`
reads mesh bounds through `assets.internal.ModelNodes`. `ember-devtools` draws. No new libraries.

## Lifecycle/resource ownership
One `Collision` per world (per scene). It holds only Java arrays; nothing to dispose. Destroyed entities leave the
grid at the next `step`; triggers report `TriggerExited` for entities destroyed while inside.

## Error handling
See "Misuse". Problems are logged once per entity (`Log.get("collision")`) and the collider is skipped; nothing
throws inside `step`.

## Performance considerations
- S3-07: the prototype's whole combat step (60 circle movers, 300 point casts, 20 boxes) was 0.15 ms on the
  emulator. Target for this implementation: **at most 0.5 ms per fixed step** on the emulator for 60 movers,
  300 circle casts, 100 static colliders and 10 triggers. A JVM benchmark test on desktop checks it against a scaled
  limit (0.2 ms), as `PickingTest` does.
- Allocation test: moves, casts and steps allocate nothing after warm-up.

## Worked example
A twin-stick player in a room: the player is a 0.4 m circle on layer 1. Walls are boxes on layer 0. Low cover is a
box with `maxY` 0.8. Enemies are circles on layer 2. Shots cast circles at y = 1 with mask `WALLS | ENEMIES`, so they
fly over the cover. A door is a trigger box; walking in queues `TriggerEntered(door, player)`.

## Acceptance criteria
1. A circle mover slides along a wall, a rotated box and a polygon. It never ends a move overlapping a blocker,
   including into corners and at speeds up to 4 radii per move.
2. Movers do not block each other. Triggers do not block.
3. Height ranges: a low wall blocks a mover (range 0–2) but not a ray at y = 1 above it.
4. Layers and masks filter moves, queries and triggers both ways.
5. `raycast` and `circleCast` return the nearest hit with the right distance, point and normal for circles, boxes
   (turned) and polygons. A ray starting inside hits at distance 0.
6. Triggers queue `TriggerEntered` once on entry and `TriggerExited` once on exit or destruction.
7. Colliders moved by teleport or changed are re-indexed by `step`; destroyed ones leave the grid.
8. Prefab JSON and level nodes (`collider: "box"`) create colliders. The level box matches the mesh bounds and the
   node's scale and turn.
9. The dev tools draw collider outlines.
10. Benchmark and allocation tests pass; `gradlew build :ember-android:lint --offline` passes; the architecture
    rules hold.

## Tests
- `CollisionMoveTest`: criteria 1–4 (slides, corners, fast moves, height, layers).
- `CollisionQueryTest`: criterion 5 for each shape, inside starts, masks, height, triggers in or out of queries.
- `CollisionTriggerTest`: criterion 6, with destruction.
- `CollisionSyncTest`: criterion 7.
- `CollisionBenchmarkTest`: the S3-07 load on desktop, timing and zero allocation.
- `LevelLoaderTest` + `ComponentSchemaTest` + `PrefabLibraryTest`: criterion 8.
- `ArchitectureTest` (existing rules): `ember.collision` depends only on rules 1–2.

## Risks/open questions
1. **Box movers.** Some games want box-shaped movers (crates pushed around). **Proposed: circles only for now;**
   add boxes when a game needs them.
2. **Mover against mover.** The player may want to be stopped by large enemies. **Proposed: not in collision;**
   kits push movers apart (F3-028, F3-030), as S3-07's prototype did.
3. **Yaw only:** a collider on an entity pitched or rolled uses only its yaw. **Proposed: accept** (planar
   collision).

## Implementation notes (2026-12-06, I3-300)
- **Package `ember.collision`:**
  - components `Collider` and `Mover`, both registered in `ComponentRegistry`;
  - the service `Collision` and its `CollisionSystem`;
  - results `MoveResult` and `RayHit`;
  - events `TriggerEntered` and `TriggerExited`;
  - the package-private `Body`, a collider's world shape. Boxes become 4-corner polygons, so every shape is a circle
    or a convex polygon wound counter-clockwise with outward normals.
- **Placement** reads the entity's world matrix: its X and Z columns map local points. Yaw, mirroring and uneven
  scale are handled; pitch and roll are flattened (open question 3).
- **The grid** is a hash of cells (a `LongMap` of `IntArray`s, pooled). `step` rebuilds every collider's shape and
  re-indexes it only when its cell range changes.
- **Moves** are cut into pieces of half the radius (at most 256). Each piece pushes the circle out of the deepest
  blocker, up to 4 passes, and drops the part of the remaining motion that goes into the surface (sliding).
- **Casts** walk the ray one cell length at a time and stop once the best hit lies before the piece just searched.
  Circles are tested against the radius sum; polygons against their edges moved out by the radius and circles at
  their corners.
- **Levels:** `ModelNodes.NodeData.bounds` (new) gives a node's local mesh bounds. `LevelLoader` turns
  `collider: "box" | "circle"` into a `Collider` before the `Collider.field` overrides apply. Prefab nodes are
  skipped: a prefab brings its own collider. Unknown values are node problems, as in F3-021.
- **Dev tools:** Debug draw → "Colliders" draws every outline at its bottom and top height, with triggers in amber.
- **Tests** (+21): `CollisionMoveTest` 6, `CollisionQueryTest` 6, `CollisionTriggerTest` 5 (sync and invalid
  colliders included), `CollisionBenchmarkTest` 2, `LevelLoaderTest` +1. `ComponentSchemaTest`, `EngineContextTest`
  and `PrefabLibraryTest` list the new components.
- **Measured:** the S3-07 load (60 movers, 300 circle casts, 100 colliders, 10 triggers) costs 0.043 ms per step on
  the desktop JVM (limit 0.2 ms) and allocates nothing over 500 steps.
- **Deviations:**
  - The `QueryFlags` named in "Scope" became `setQueryTriggers` (stated in the API sketch).
  - Invalid layers are logged, not thrown, so `step` never throws.
  - The test-only component `Mover` in the data and dev-tools tests was renamed `Glider`, because the engine now
    registers `Mover`. A game with its own `Mover` must register it under another name.
  - `Mover`'s result fields appear in the component schema output.
