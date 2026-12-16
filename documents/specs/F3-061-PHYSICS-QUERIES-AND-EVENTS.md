# F3-061 — Physics queries, triggers and contacts

- Status: Approved by the developer and implemented 2026-12-16 (I3-710)
- Phase: 5
- Module / package: `ember-physics` (`dev.ember3d.physics`); Javadoc of two events in `ember.collision`;
  `demos/demo-physics`
- Depends on: F3-060 (physics base), F-019 (event bus); F3-023 (planar collision) as the model for names
- Tasks: I3-710

## Goal
A game can ask the physics scene what is where (a shot, a blast, the ground below), and learns when something enters a
zone or hits something. The character, the cameras and the Phase 5b shooter need it.

## Scope
- **Casts:** the first body along a ray, or touched by a moving sphere, box or capsule: entity, distance, point and the
  surface's direction.
- **Overlaps:** all bodies that touch a sphere, box or capsule.
- **Both** take a mask of layers; casts can also leave out one entity, such as the shooter.
- **Triggers:** a `RigidBody` with `trigger = true` is a zone that stops nothing. `TriggerEntered` and `TriggerExited`
  are queued on the event bus; `inside` lists what a zone holds.
- **Hits:** a body with `hitSpeed` above 0 reports when it strikes something, or is struck, at that speed or faster:
  `BodiesHit`, with place, direction and speed, for sounds, damage and breaking.
- **The kit's trigger zones** (`TriggerZone`, `ZoneEntered`) work with physics zones without a change.
- **`demo-physics`:** a zone that counts what is inside, hits with their speed, and a blast.

## Non-goals
- An event when two bodies part, and a list of what a body touches: see question 2.
- All bodies along a ray (a piercing shot): ask again from the last hit with that entity left out.
- Finding triggers by rays and overlaps. Hit zones on characters come with ragdolls (Phase 5b).
- Queries against a body's exact part or material; changing contacts while they happen (one-way platforms: F3-065).
- Explosions, damage and breaking as ready parts: the game or a kit builds them from this.
- Any change to planar collision's behaviour.

## User-facing behaviour
```java
Physics physics = new Physics(world(), context.assets(), context.events());

// A shot: the first thing the mask allows, but not the shooter
if (physics.raycast(muzzle, direction, 50f, SOLID | ENEMY, shooter, hit)) {
    physics.addImpulseAt(hit.entity, push.x, push.y, push.z, hit.point.x, hit.point.y, hit.point.z);
}

// A blast: everything near, unless a wall is in between
physics.overlapSphere(centre, 4f, PROPS | ENEMY, found);

// A crate that breaks when it is hit hard
crate.hitSpeed = 5f;
context.events().on(BodiesHit.class, e -> {
    if (e.a() == crateEntity && world().isAlive(crateEntity)) {
        breakIt(crateEntity, e.speed());
    }
});
```
A zone in a prefab: `"RigidBody": { "trigger": true, "shape": "BOX", "halfExtents": [2, 1, 2], "mask": 2 }`.

- **Masks:** a query finds a body if the body's `layer` is in the query's mask. The body's own mask is not asked.
- **Direction** need not have length 1; with length 0 nothing is found. Distances are in metres.
- **A cast that starts inside or touching a body** hits it at distance 0, as in planar collision.
- **`hit.normal`** points out of the surface, towards where the cast came from.
- **Meshes** are hit from both sides, but are surfaces, not solids: a sphere wholly below the ground overlaps nothing.
- **Queries see** the bodies as they were after the last step. A body added since then is found after the next one.
- **A zone notices** dynamic and kinematic bodies, also sleeping ones, if both masks agree; no static bodies and no
  other zones. A `STATIC` zone stays where it was made; a `KINEMATIC` one follows its `Transform`, such as the range in
  which an enemy notices the player.
- **Leaving:** `TriggerExited` also comes when one of the two is destroyed or loses its `RigidBody`, so check
  `world.isAlive`. When the scene ends nothing is sent.
- **Events are queued** in the step and handled after it, on the game's thread. Handlers may change bodies and destroy
  entities.

## API sketch
```java
@PublicApi public final class Physics implements Disposable {
    public Physics(World world);                                            // as now; without events
    public Physics(World world, PhysicsConfig config);                      // as now; without events
    public Physics(World world, Assets assets, EventBus events);            // replaces (World, Assets)
    public Physics(World world, Assets assets, EventBus events, PhysicsConfig config);   // replaces the one without it

    public boolean raycast(Vector3 from, Vector3 direction, float maxDistance, int mask, CastHit out);
    /** Leaves out the entity {@code ignore}; World.NONE for none. */
    public boolean raycast(Vector3 from, Vector3 direction, float maxDistance, int mask, int ignore, CastHit out);
    public boolean sphereCast(Vector3 from, float radius, Vector3 direction, float maxDistance, int mask, int ignore,
            CastHit out);
    /** {@code rotation} null: not turned. */
    public boolean boxCast(Vector3 from, Vector3 halfExtents, Quaternion rotation, Vector3 direction,
            float maxDistance, int mask, int ignore, CastHit out);
    public boolean capsuleCast(Vector3 from, float radius, float height, Quaternion rotation, Vector3 direction,
            float maxDistance, int mask, int ignore, CastHit out);

    /** Clears {@code out}, adds each entity once, returns how many. */
    public int overlapSphere(Vector3 centre, float radius, int mask, IntArray out);
    public int overlapBox(Vector3 centre, Vector3 halfExtents, Quaternion rotation, int mask, IntArray out);
    public int overlapCapsule(Vector3 centre, float radius, float height, Quaternion rotation, int mask, IntArray out);

    /** What the zone held after the last step; returns how many. */
    public int inside(int trigger, IntArray out);
}
@PublicApi public final class CastHit {
    public int entity = World.NONE;
    public float distance;                        // how far the ray or the shape's centre went
    public final Vector3 point = new Vector3();   // on the surface hit
    public final Vector3 normal = new Vector3();  // out of the surface, length 1
}
@PublicApi public final class RigidBody {         // new fields
    public boolean trigger;                       // a zone: stops nothing, reports what enters and leaves
    public float hitSpeed;                        // m/s; hits at this speed or faster are reported; 0 none
}
/** Two bodies struck each other. {@code a} asked for it ({@code hitSpeed}); the normal points from b to a. */
@PublicApi public record BodiesHit(int a, int b, float x, float y, float z,
        float normalX, float normalY, float normalZ, float speed) { }

// Reused from ember.collision: TriggerEntered(trigger, entity), TriggerExited(trigger, entity)
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** one call with an `if` for a shot; one field and one handler for a zone or a hit.
- **Names** follow planar collision: `raycast`, `sphereCast` beside `circleCast`, `overlapSphere` beside
  `overlapCircle`, `inside`, `trigger`. `CastHit` is not called `RayHit`, as that is the planar one.
- **`Vector3` arguments** where F3-060 has loose numbers: a cast would otherwise take up to 13. They are only read.
- **Units:** metres, m/s. `hitSpeed` is the speed along the normal, so sliding along a wall is not a hit.
- **Per-frame calls:** rays and overlaps allocate nothing. Casts of shapes allocate about 100 bytes a call: the library
  wants new objects for each. Each event is a small record.
- **Cost:** named in the Javadoc from the measurements below.
- **Misuse:** non-finite numbers, sizes of 0 or below, a negative distance and a null `out` throw
  `IllegalArgumentException` or `NullPointerException` naming the argument; an `ignore` without a body is no mistake.

## Data model
`RigidBody` gains `trigger` and `hitSpeed`, read from JSON like the other fields. Changing them needs
`physics.refresh(entity)`, as with shape and layer. Nothing is saved.

## How it works
- **Masks without callbacks:** the library asks a filter for every candidate. One row of the pair table F3-060 already
  has is kept for queries, and rewritten when a query's mask differs from the last one's. A filter in Java would make a
  ray 60% dearer (0.94 instead of 0.59 µs).
- **Zones are not bodies of the library.** After a step each zone asks with its own shape what overlaps it, compares
  with the step before and queues the difference, as planar collision does. The library's own sensors would have to
  stay awake to see sleeping bodies, so a scene with a zone would never rest, and would need the contact callbacks.
  Zones therefore do not count as bodies: `hasBody` is false, `bodyCount` leaves them out.
- **A sleeping scene costs nothing still:** zones are looked at when something is awake, or a zone or body was added,
  moved or removed.
- **Hits** come from the library's contact callbacks, on the game's thread, as there are no workers. They only write
  numbers into arrays; the events are queued after the step, at most one per pair and step, the fastest. The callbacks
  are switched on only while a body with `hitSpeed` exists.

## Measured before writing (desktop, 2026-12-16)
A probe on the real library, with F3-060's heap of 200 bodies. It is not part of the repository.

| | Time | Java garbage |
|---|---|---|
| One ray | 0.59 µs | 0 B |
| One sphere cast | 3.1 µs | 104 B |
| One sphere overlap in the heap (6 bodies found) / in empty air | 4.7 / 0.09 µs | 0 B |
| Another mask than the last query's, 10 layer pairs in use | 0.14 µs | 0 B |
| A step of the heap without / with contact callbacks (270 a step) | 1.01 / 1.10 ms | 0 B |

And what it taught about the library:
- A ray that hits a mesh from behind returns the surface's own normal, away from the ray. It must be turned.
- Casts of shapes ignore the back of a mesh unless told otherwise; rays do not. Both shall hit.
- An overlap with a mesh returns the same body once per triangle (6 times for a 1 m sphere). Entities must be counted
  once.
- The speeds in the callback are those before the collision, also for `fast` bodies: 56.7 m/s for a ball sent at 57, and
  7.4 m/s for one that fell 2.7 m.

## Lifecycle/resource ownership
`Physics` owns the shapes used for queries and zones and frees them with the scene. The box and sphere are one shape
each, scaled; the last few capsule sizes are kept. `CastHit` and `IntArray` belong to the caller and are reused.

## Error handling
- A **zone** that is `DYNAMIC` (it would fall through everything) or a `MESH` (a surface has no inside) is logged once
  with the field's name and not made.
- **Zones or `hitSpeed` without an `EventBus`:** `inside` works; a warning is logged once that nothing will be reported.
- A negative or non-finite **`hitSpeed`** is logged once, and the body reports nothing.
- **Nothing may be thrown into the library:** what goes wrong in a callback is kept and thrown after the step.

## Performance considerations
On the phone, release build, in the heap of 200 bodies:
- 100 rays at most 0.5 ms; 20 capsule casts at most 0.5 ms (S3-02: 0.17 and 0.12 ms);
- hits switched on add at most 0.5 ms to a falling step;
- 50 zones, 10 of them in the heap: at most 0.3 ms; everything asleep: no more than without zones.

## Worked example
`demo-physics` gets:
- a **zone**, drawn as a flat marked square beside the heap, with the number of bodies in it in the caption;
- **hits:** the thrown ball has `hitSpeed = 3`; the caption shows the last hit's speed, and a small flash marks the
  place;
- **"Blast"** (key B and a button): pushes what is within 4 m of the heap's middle, less with distance, and only what a
  ray from there reaches first.

## Acceptance criteria
1. A ray hits box, sphere, capsule, hull and mesh at the right distance, point and normal, within 1 mm, from outside,
   and a mesh also from behind. From inside a solid shape the distance is 0.
2. Casts of sphere, box (also turned) and capsule stop where they touch, within 1 cm; one that starts overlapping hits
   at distance 0. A sphere cast does not pass a mesh from either side.
3. Overlaps give each entity once, also for a mesh, and nothing beside the shape.
4. Masks: queries with alternating masks always give the bodies of their own mask, also for layers first used later.
   `ignore` leaves out exactly that entity and finds what is behind it.
5. A zone reports each body once on entering and once on leaving: falling through, teleported in and out, asleep
   inside, destroyed inside, component removed. `inside` agrees at every step.
6. A kinematic zone that moves over a sleeping body reports it and does not wake it.
7. A body dropped from 2.7 m reports one hit of 7.3 m/s, within 3%; one that slides or rests reports none. A `fast` ball
   at 57 m/s reports its wall. Two bodies that both ask give one event.
8. Handlers can destroy both bodies, add bodies and query. An exception in a handler leaves the physics usable.
9. `TriggerZone` of the kit works with a physics zone, its filters included.
10. Every mistake under "Misuse" and "Error handling" gives its message, and none ends the program.
11. Rays and overlaps allocate nothing; 500 scenes with zones, hits and all queries do not grow the process.
12. A sleeping scene with zones stays asleep.
13. The demo shows zone, hits and blast on desktop and on the phone, and the budgets above hold.
14. `gradlew build` passes.

## Tests
- `ember-physics`: `RaycastTest` (1, 4), `ShapeCastTest` (2, 4), `OverlapTest` (3, 4), `TriggerTest` (5, 6, 12),
  `HitTest` (7, 8), `QueryMisuseTest` (10), `QueryBudgetTest` (11, times on desktop); more in `LifecycleTest` (11) and
  `PhysicsDataTest` (the new fields).
- `demo-physics`: `KitZoneTest` (9), with `kit-gameplay` as a test dependency. `ember-physics` itself may not use kits.
- By hand: 13.

## Risks/open questions
1. **The trigger events are planar collision's own,** `TriggerEntered` and `TriggerExited`. **Proposed: yes.** The kit's
   zones then work at once, and a game learns one pair of events. A game that uses both kinds of collision cannot tell
   from the event which one sent it, only from the entity.
2. **No event when bodies part.** **Proposed: leave it out.** The library reports contacts per triangle, and they come
   and go while a body rests or slides, so a reliable one costs bookkeeping for every contact. The character (F3-064)
   has its own ground check. It can be added later without changing anything here.
3. **Rays do not find zones,** unlike planar collision, which has a switch for it. **Proposed: yes,** until a game needs
   it.
4. **Two constructors of `Physics` change.** Only `demo-physics` uses them. The API is not fixed before the phase gate.
5. **The cost of contact callbacks on the phone** is not known: calls from the library into Java are dearer there than
   on desktop. If the budget fails, `hitSpeed` stays but its price is written into the Javadoc and the guide.

## Implementation notes (2026-12-16)
The four proposals under "Risks/open questions" are approved with the spec. All criteria are met, with two limits: the
budget for zones is met with nothing to spare, and a sleeping scene with 50 zones costs 0.004 ms more than one without.
Screenshot: `F3-061-queries.png` (the phone, release build, after a throw and a blast).

**Measured** ("Measure" in `demo-physics`: the heap of 200 in a world of its own, no drawing; medians)

| | Desktop | Phone, release (3 runs) | Budget on the phone |
|---|---|---|---|
| 100 rays into the heap | 0.12 ms | 0.19 to 0.21 ms | 0.5 ms |
| 20 capsule casts into the heap | 0.07 ms | 0.14 to 0.15 ms | 0.5 ms |
| A falling step, alone | 0.68 ms | 1.30 to 1.31 ms | |
| Contacts reported, added to it | 0.05 ms | 0.13 to 0.20 ms | 0.5 ms |
| 50 zones, 10 in the heap, added to it | 0.14 ms | 0.29 to 0.30 ms | 0.3 ms |
| All asleep, without / with 50 zones | 0.004 / 0.005 ms | 0.024 / 0.028 ms | no more than without |

- **Zones** first took 0.30 to 0.33 ms. Now their place is handed to the library only when it changes. The rest is the
  library's own search in the heap. What is left asleep is the look whether each zone's entity still lives.
- **In the running demo** a step takes 3.5 to 3.9 ms while the heap falls and up to 5 ms after a blast, over the 3 ms of
  F3-060 as before, for the reason given there.
- **Queries on desktop** (`QueryBudgetTest`): ray 0.7 us, sphere and capsule cast 2.8 us, overlap in the heap 2.9 us.

**What was found on the way**
- **The library never lets go of a contact listener's Java object,** also after `dispose`. One per scene kept every
  scene's arrays and ended a run of some 2500 scenes out of memory. There is now one listener for the whole program that
  passes its calls to the scene that steps (`HitListener`). 20 000 scenes then ran without growth.
- `LifecycleTest` did not see this, as it left out the Java heap. It now measures that too (2 MB allowed). The scenes
  became larger and with them the noise, up to 6 MB, so it runs 3000 scenes instead of 500 and allows 10 MB for 2000,
  the same per scene as before: nine runs gave 0 to 0.5 MB.
- `Reset` of the library's cast collector keeps the old hit, so each cast makes a new one.
- A contact with a mesh may lie a little ahead of a rolling ball, where its surface does move towards the ground: 0.5
  m/s for a ball rolling at 5 m/s. A ball's spin is therefore left out of the hit speed. A capsule rolling on its side
  can still report such hits; a `hitSpeed` of 1 and more is safe.

**Deviations**
1. Casts of shapes make 384 bytes of garbage a call, not about 100: the wrappers of the library's results count too.
2. Moving bodies may have 127 different pairs of layer and mask, not 128: one is now kept for queries.
3. The demo's zone is a see-through box of its real size, not a flat square. The flash is a light.
4. The tests for rays and for casts are one class, `CastTest`.
5. A ray from inside a solid body finds that body at distance 0, as specified. A blast whose middle is inside a body
   must therefore ignore that body; the demo shows how.
6. A refresh of a zone reports nothing anew: what is in it stays in it.

**Not done:** the Android 10 emulator was not run again; it is due at the phase gate.
