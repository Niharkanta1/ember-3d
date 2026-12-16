# F3-060 — Physics base

- Status: Implemented (I3-700, 2026-12-16); approved by the developer the same day. Tried on Android 10
  (emulator) and 13 (phone)
- Phase: 5
- Module / package: new module `ember-physics`, package `dev.ember3d.physics`; one hook in `ember.ecs`; build files;
  new demo `demos/demo-physics`
- Depends on: ADR3-005 (Jolt through xJolt 5.3.0.2, no xJolt types in the API), ADR3-004 (minSdk 29 with physics),
  F3-001 (Transform), F3-003 (data layer); spike S3-02
- Tasks: I3-700

## Goal
Bodies that fall, collide, stack and come to rest in 3D, as components beside `Transform`. The later physics tasks
(queries, levels, joints, the character) and the Phase 5b shooter build on it.

## Scope
- **`RigidBody` component**, one shape per body:
  - types `STATIC` (never moves), `DYNAMIC` (moved by forces) and `KINEMATIC` (moved by the game, pushes others);
  - shapes `BOX`, `SPHERE`, `CAPSULE`, `HULL` (convex, round a set of points) and `MESH` (any triangles, `STATIC` only);
  - mass or density, friction, bounce, damping, gravity scale, layer and mask, optional locked rotation, and `fast`
    for small quick bodies that must not pass through thin walls.
- **Hull and mesh shapes** from a model asset or from vertices given in code (the generated ground of Phase 5b).
- **`Physics` service** with `PhysicsSystem`: steps in `FIXED` on the game thread without worker threads, then writes
  the poses to `Transform`. Drawing is already smooth, as `World` interpolates transforms.
- **Moving bodies from code:** velocity, spin, force, impulse at a point, awake or asleep.
- **Sleep:** bodies at rest fall asleep and then cost nearly nothing. See "Bodies at rest".
- **Fall limit:** a body below a height, -100 m by default, is stopped and put to sleep.
- **Memory:** everything native is freed when the scene ends.
- **Build:** a game whose core uses `ember-physics`, directly or through a kit, gets the desktop or Android natives,
  minSdk 29 and the R8 rules without writing anything else.
- **`demos/demo-physics`**: 200 bodies on uneven ground, a ball thrown by click or tap, reset, step time and number of
  bodies awake on screen. Later physics tasks add to it.

## Non-goals
- Rays, sweeps, overlaps, triggers, contact events (F3-061); colliders from levels and maps, the editor, debug drawing
  (F3-062); joints and platforms along a path (F3-063); the character (F3-064).
- Several shapes on one body: decided in F3-062, where levels show the need. A hull covers most props.
- Vehicles, ragdolls, soft bodies. The same result on different devices (S3-02: 64-bit ARM differs).
- Any change to `ember.collision`; games may use both.

## User-facing behaviour
```java
Physics physics = new Physics(world());
world().addSystem(new PhysicsSystem(world(), physics));      // frees the memory when the scene ends

int floor = world().create();
world().add(floor, new Transform());
RigidBody ground = new RigidBody();                          // a static box by default
ground.halfExtents.set(20f, 0.5f, 20f);
ground.offset.set(0f, -0.5f, 0f);
world().add(floor, ground);

int crate = context.prefabs().spawn(world(), "prefab.crate", 0f, 5f, 0f);   // falls, lands, comes to rest
physics.addImpulse(crate, 0f, 0f, 200f);                                    // from the next line on, or any time later
```
A prefab: `"RigidBody": { "type": "DYNAMIC", "shape": "BOX", "halfExtents": [0.3, 0.3, 0.3], "density": 300 }`.

- A **dynamic** body writes its entity's `Transform` while awake. If the game changes the transform, the body moves
  there, wakes and keeps its velocity. Use `teleport` so the jump is not blended.
- A **kinematic** body goes where its `Transform` says by the end of the step, with the velocity that needs, so it
  carries and pushes what it touches. `teleport` does not push: the body is placed there.
- A **static** body is read once. After changing it, and after changing shape, type, mass or layer of any body, call
  `physics.refresh(entity)`.
- Components added or removed and entities destroyed are noticed at the next step.

## API sketch
```java
@PublicApi public final class RigidBody {                 // component
    public enum Type { STATIC, KINEMATIC, DYNAMIC }
    public enum Shape { BOX, SPHERE, CAPSULE, HULL, MESH }
    public Type type = Type.STATIC;
    public Shape shape = Shape.BOX;
    public final Vector3 halfExtents = new Vector3(0.5f, 0.5f, 0.5f);   // BOX
    public float radius = 0.5f;                            // SPHERE, CAPSULE
    public float height = 2f;                              // CAPSULE: whole height along Y, with both ends
    public String model;                                   // HULL, MESH: model asset ID
    public float[] vertices;                               // HULL, MESH instead of a model: x, y, z, ...
    public int[] indices;                                  // MESH with vertices: three per triangle; from code only
    public final Vector3 offset = new Vector3();           // the shape's centre in the entity's space
    public float density = 500f;                           // kg/m3 (wood); the mass follows the shape's volume
    public float mass;                                     // kg; above 0 it replaces the density
    public float friction = 0.6f;
    public float bounce;                                   // 0 none, 1 full
    public float linearDamping = 0.05f, angularDamping = 0.5f;    // share of the speed lost per second, roughly
    public float gravityScale = 1f;
    public boolean lockRotation;                           // stays upright
    public boolean fast;                                   // checked along its whole path in a step
    public final Vector3 startVelocity = new Vector3();    // m/s
    public final Vector3 startSpin = new Vector3();        // degrees per second around X, Y, Z
    public int layer;                                      // 0-31
    public int mask = ~0;                                  // the layers it meets; both bodies must agree
}
@PublicApi public final class PhysicsConfig {
    public final Vector3 gravity = new Vector3(0f, -9.81f, 0f);
    public int maxBodies = 8192;                           // all bodies; fixed for the scene
    public int maxMovingBodies = 512;                      // dynamic and kinematic; sets the contact memory
    public float fallLimit = -100f;                        // world Y
}
@PublicApi public final class Physics implements Disposable {
    public Physics(World world);                           // defaults
    public Physics(World world, PhysicsConfig config);
    public void setGravity(float x, float y, float z);     // wakes every body
    public Vector3 getVelocity(int body, Vector3 out);     // m/s
    public void setVelocity(int body, float x, float y, float z);
    public Vector3 getSpin(int body, Vector3 out);         // degrees per second
    public void setSpin(int body, float x, float y, float z);
    public void addForce(int body, float x, float y, float z);        // newtons, for the next step only
    public void addImpulse(int body, float x, float y, float z);      // newton seconds, at once
    public void addImpulseAt(int body, float x, float y, float z, float atX, float atY, float atZ);  // world point
    public float getMass(int body);                        // kg; 0 for static and kinematic bodies
    public boolean hasBody(int entity);
    public boolean isAwake(int body);
    public void wake(int body);
    public void refresh(int entity);                       // rebuild after changing the component; keeps the velocity
    public int bodyCount();
    public int awakeCount();
    public void step(float delta);                         // PhysicsSystem calls it
    @Override public void dispose();                       // PhysicsSystem calls it; a second call does nothing
}
@PublicApi public final class PhysicsSystem extends EntitySystem {    // FIXED
    public PhysicsSystem(World world, Physics physics);
}
@PublicApi public final class PhysicsComponents implements ComponentSetup { }   // a game's setup calls it

// ember.ecs, new:
public abstract class EntitySystem {
    /** Called once when the world is cleared (scene exit): free what the system owns. */
    protected void removed() { }
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** two lines for the scene, one component per body; every field has a default (a static 1 m box).
- **Names:** `RigidBody`, `KINEMATIC`, `addImpulse` as elsewhere. `bounce` for restitution, `fast` for continuous
  collision and `spin` for angular velocity are the plain words. `Collider` stays the planar one.
- **Units and conventions:** metres, kilograms, seconds, newtons; Y up; spin in degrees per second.
- **Per-frame calls:** `step` and all getters and setters allocate no Java objects. Creating a body or hull does.
- **Cost:** `step` grows with the awake bodies and their contacts; static and sleeping bodies cost only a check that
  they still exist. `MESH` and `HULL` are built when the body is made, which the Javadoc says.
- **Internal state:** no body, shape or ID of the library leaves the package.
- **Misuse:**
  - a call for an entity without a body throws `IllegalArgumentException` naming the entity and the likely reason
    (no `RigidBody`, or rejected for a reason that was logged);
  - a `MESH` that is not static, a hull with fewer than 4 points, no volume, a size of 0 or below, a layer outside
    0 to 31 or an unknown model: logged once per entity with the field's name, no body is made;
  - a component added while a system runs is attached after that system, so `addImpulse` right after `add` would throw
    inside a system. `startVelocity` and `startSpin` are for that, and the message says so;
  - no `PhysicsSystem` added: nothing moves. The first call of a setter in a later frame logs a warning.

## Data model
`RigidBody` is registered by `PhysicsComponents`, as `ember-core` cannot name it. The fields use kinds the data layer
has (enum, float, vector, string, float array); `indices` is set from code only. Entity scale multiplies the shape when
the body is made; spheres and capsules take the largest of the axes that matter. A parent is allowed: poses are
read and written in world space.

## Dependencies
- `ember-physics` uses `ember-core` (rule 8) and `jolt-core`; games bring the natives through the build files.
- xJolt 5.3.0.2 and jParser 1.0.0 are registered and already downloaded. **Nothing new to download.**
- **Build changes:**
  - root `build.gradle`: entry for `:ember-physics`; demo and game cores may use it;
  - `gradle/ember-android-app.gradle` looks whether the core uses `ember-physics`, directly or through a kit, and then
    adds the two Android natives without `x86`, sets minSdk 29 and adds the module's R8 rules;
  - `gradle/ember-desktop-app.gradle` adds the desktop natives in the same case;
  - `tools/android-api-check` also checks the new module's sources.
- **Architecture test** in the module: types of `jolt` and `com.github.xpenatan` only in
  `dev.ember3d.physics.internal`, and in no public signature.

## Lifecycle/resource ownership
- The natives load once for the process, at the first `Physics` (S3-02: 7 to 25 ms on the phone).
- One `Physics` per world. `World.clear()` now calls `removed()` on its systems, and `PhysicsSystem` then disposes
  `Physics`. Today a system cannot learn that its scene ended, and a game would have to remember it in `exit()`.
- Bodies hold their shapes; equal hulls and meshes of one model and scale are shared within the scene.
- The traps of S3-02 are dealt with in the internal package: shapes are released and not disposed, returned objects are
  copied at once, and `JoltNew.MeshShapeSettings` is not used.

## Error handling
- **Natives do not load** (Android below 10): `IllegalStateException` that names the Android version and minSdk 29.
- **More bodies than allowed:** the new one is refused, logged once with the field to raise (`maxBodies`,
  `maxMovingBodies`).
- **Too many contacts:** the library ends the whole program, which Java cannot catch. Tried on 2026-12-16 on desktop:
  1000 boxes pressed into each other at the spike's limit of 2048 contacts ended the JVM; 8192 was too few and 16384
  enough. So the module reserves 16 contacts for each allowed moving body, the memory for them, and refuses bodies
  beyond the limit instead of risking it.

## Bodies at rest
S3-02 reported 188 of 200 bodies awake after 10 s. Repeated on desktop on 2026-12-16 with the same heap, for 30 s:

| 200 bodies | Awake at 5 / 10 / 15 / 20 / 30 s | Of these, fell off the edge |
|---|---|---|
| Mixed, uneven ground, Jolt's defaults | 188 / 176 / 172 / 23 / 17 | 15 |
| Mixed, uneven, this spec's defaults | 185 / 176 / 7 / 4 / 3 | 3 |
| Mixed, flat, this spec's defaults | 175 / 22 / 13 / 11 / 11 | 11 |
| Boxes only, flat, Jolt's defaults | 151 / 143 / 104 / 88 / 72 | 0 |
| Boxes only, flat, this spec's defaults | 0 / 0 / 0 / 0 / 0 | 0 |

So sleeping works; the spike stopped looking too early. There were three causes:
- **Touching bodies sleep only together,** and one rolling ball keeps a heap awake. Hence an angular damping of 0.5
  instead of 0.05.
- **Jolt counts 3 cm/s as moving,** and stacks of boxes tremble more than that. Hence 10 cm/s, kept for half a second.
- **Bodies that fell off the edge** fall for ever. Hence the fall limit.

The price: something that moves more slowly than 10 cm/s by itself stops. Kinematic bodies are not affected. Hinged
doors are checked in F3-063.

## Performance considerations
- **Phone, release build:** 200 falling bodies at most 3 ms a step, reading the poses included (S3-02: 1.4 and 0.06 ms);
  the same heap asleep at most 0.2 ms.
- **Memory:** the contact memory is about 10 MB with the defaults (864 bytes a contact, measured, plus a reserve).
- A desktop test checks step time and that `step` allocates nothing in Java.

## Worked example
`demo-physics`: ground made from a height function as vertices and indices; 200 crates, balls and barrels from prefabs;
a click throws a ball with `startVelocity` and `fast`. After some seconds the display shows 0 awake; a thrown ball wakes
only what it touches.

## Acceptance criteria
1. Dropped bodies of each shape come to rest on a static box and on a mesh, within 2 cm of the right height.
2. 200 mixed bodies in a heap on uneven ground: after 20 s at least 95% are asleep, and none fell through. 200 boxes on
   flat ground: all asleep after 10 s.
3. A kinematic box pushes and carries a dynamic one; teleporting it pushes nothing.
4. Layers and masks: a body meets another only if both masks allow it, also for layers first used while playing.
5. A `fast` ball of 10 cm radius at 57 m/s stops at a wall 10 cm thick. Without `fast` it passes.
6. Writing a dynamic body's transform moves it and wakes it; its velocity stays.
7. Mass follows density, shape and scale; `mass` replaces it. Impulse divided by mass gives the change in velocity.
8. Destroying an entity, removing the component and leaving the scene free the body. 500 scenes do not grow the
   process's memory by more than 5 MB after the first 100.
9. Every mistake under "Misuse" gives its message, and none ends the program.
10. Bodies beyond the limits are refused. 512 moving boxes pressed into each other do not end the program.
11. `demo-physics` runs on desktop and on the phone in debug and release, within the budgets.
12. Demos and Ember Shooter keep minSdk 23 and contain no physics library; `demo-physics` gets 29 without saying so.
13. `gradlew build` passes.

## Tests
- `ember-physics`, headless with the real desktop natives: `RestTest` (1, 2), `KinematicTest` (3), `LayerTest` (4),
  `FastBodyTest` (5), `TransformSyncTest` (6), `MassTest` (7), `LifecycleTest` (8), `MisuseTest` (9, 10),
  `PhysicsStepBudgetTest`, `ArchitectureTest`, prefab JSON in `PhysicsDataTest`.
- `ember-core`: `removed()` is called once per system by `World.clear()`, also if one of them throws.
- By hand: 11 and 12 (the merged manifests and APK contents).
- **Android 10:** one run on an API 29 emulator at the end of this task, if the developer agrees to the image's
  download. Its size is told first.

## Risks/open questions
1. **A new demo.** The plan names none for this task. **Proposed: `demo-physics`,** as the module must be seen and timed
   on the phone, and F3-061 to F3-064 need the same place. It replaces `demos/spike-s3-02`, which can then be deleted
   if the developer agrees.
2. **One shape per body** for now. **Proposed: yes,** decided again in F3-062: the shape `HULLS` makes one body of several
   hulls, one for each mesh node of a model.
3. **Static bodies are read once,** unlike planar colliders, which are checked every step. **Proposed: yes;** a level has
   thousands, and checking them costs time on the phone.
4. **The library can still end the program** if a scene makes more than 16 contacts per moving body, for example many
   hulls inside a fine mesh. The worst case tried, boxes pressed into each other, stayed below it.
5. **API 29 to 32 were never tried** (S3-02). Until the emulator run, support for Android 10 to 12 is an assumption.

## Implementation notes (2026-12-16)
All criteria are met but for one part of 11: on the phone a step with the heap falling takes 1.3 ms when measured by
itself, but 3.4 to 3.7 ms inside the running demo. Screenshot: `F3-060-heap.png` (the phone, release build).

**Measured** (200 bodies: crates, balls and barrels as hulls, on a mesh of 1152 triangles)

| | Falling | All asleep |
|---|---|---|
| Desktop, `PhysicsStepBudgetTest` | 0.61 ms median, 0 B of Java garbage | |
| Desktop, in the demo | 1.3 ms average | 0.01 ms |
| Phone, release, "Measure" (no drawing in between, second run) | 1.31 ms median, 1.78 ms p95 | 0.025 ms |
| Phone, release, in the demo at 60 FPS | 3.4 to 3.7 ms average | 0.10 to 0.17 ms |
| Phone, debug, in the demo | 4.0 ms average | 0.37 ms |

- The same work takes nearly three times as long in the running demo. The likely cause is the processor's lower speed
  when a frame leaves time to spare; this was not proven. The budget of 3 ms is thus met for the work itself, as S3-02
  measured it, and not for what the demo shows. The frame has room: 60 FPS allows 16.7 ms.
- **First version on the phone:** 0.33 ms with all asleep. Now a step is skipped when nothing is awake, only the awake
  bodies' poses are read, and the library's interface without locks is used, as there is one thread.
- **Sleep:** on desktop 181, 24, 14 and 0 bodies awake after 5, 10, 15 and 20 s. On the phone 0 after 22 to 24 s.
- **Memory:** no growth in three runs of 4000 scenes (the process stays within 0.1 MB for a thousand scenes and more).
  Java's own memory jumps by up to 18 MB now and then, which failed the first form of `LifecycleTest` once at 5.5 MB. It
  now takes the median of eight stretches of 50 scenes and allows 2 MB for 400 scenes instead of 5: 10 clean runs gave
  -0.3 to 0.5 MB, and 6 runs with the smallest leak planted on purpose 3.3 to 7.5 MB.
- **Build (12):** `demo-empty` and Ember Shooter: minSdk 23 and no physics library. `demo-physics`: 29, with `libjolt.so`
  and `libidl.so` for arm64-v8a, armeabi-v7a and x86_64, and no x86. Its release APK (R8) is 17.1 MB.

**Deviations**
1. `Physics` also has constructors with `Assets`, `(World, Assets)` and `(World, Assets, PhysicsConfig)`: bodies shaped
   by a model need them. Without them such a body is refused with a message.
2. New in the core's API: `ModelGeometry` (a model's triangles, from its asset) and `Transform.jumps()`, which counts
   teleports. `World` stores the last poses before `FIXED`, so a teleport could not be told from a movement.
3. The library lets resting bodies sink 2 cm, exactly the limit of criterion 1. The module sets 1 cm.
4. Bodies asleep on something that is removed, refreshed or teleported are woken; the library does not do that.
5. Forces and impulses on static and kinematic bodies do nothing. Numbers that are not finite throw
   `IllegalArgumentException`; a broken `Transform` is logged once. `bounce` is held at 1 at most.
6. At most 127 different pairs of layer and mask for static bodies and 128 for moving ones; further ones are refused.
   (127 for both since F3-061.)
7. `MESH` with `vertices` and no `indices` takes the points three by three.
8. The demo has a "Measure" button: it steps the same heap in a world of its own without drawing.

**Android 10** (risk 5; emulator `ember-api29`, x86_64, 2026-12-16): the natives load and `demo-physics` runs in debug
and release. Throwing, "Again" and "Measure" work, the release build came back from the background three times and
started five more times, with no crash in the log. The heap is asleep after 20 s. Times there are the PC's, not a
phone's. The image is in `D:\Android\SDK`, the device in `D:\Android\android-avd`; for the phase gate start it with
`emulator -avd ember-api29 -gpu host -feature GLESDynamicVersion -no-snapshot`.

**For F3-061:** the library's plain `BroadPhaseLayerFilter` and `ObjectLayerFilter` let nothing through. Queries must use
`DefaultBroadPhaseLayerFilter` and `DefaultObjectLayerFilter`; layer 0 is reserved for them (`Layers.SEARCH`).

**Open**
- 32-bit and 64-bit ARM on Android 10 to 12, and anything on 11 and 12, were not tried: the emulator is x86_64.
- Whether `demos/spike-s3-02` is deleted, now that `demo-physics` replaces it.
