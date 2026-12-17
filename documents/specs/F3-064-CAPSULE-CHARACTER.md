# F3-064 — The capsule character

- Status: Implemented (2026-12-17), approved the same day
- Phase: 5
- Module / package: `kit-gameplay` (`kit.character`, `kit.common`), `ember-physics`, new module `kit-physics`
- Depends on: F3-061 (queries), F3-063 (platforms), F3-028 (the planar character stays as it is), S3-02
- Tasks: I3-740

## Goal
A character that walks on uneven ground, up slopes and steps, falls, rides platforms and pushes crates, for any camera:
from the side, from behind or from above. It is the base for the abilities of F3-065 and for the physics shooter.

## Scope
- **`CharacterController`,** a component in `kit.character`: walking, gravity, falling, turning; its state for
  animation, sound and abilities.
- **`CharacterBackend`,** the small interface the kit moves characters through. `kit-gameplay` may not use
  `ember-physics` (rule 8), and tests can use a simple one.
- **`PhysicsCharacters`** in the new bridge module `kit-physics`: the backend on `ember-physics`.
- **A capsule in `ember-physics`:** `CapsuleBody` and `Physics.moveCapsule`, on Jolt's `CharacterVirtual` (S3-02).
- **Platforms:** carried and turned by them, their speed kept when they start down and when jumping or stepping off.
- **Pushing** dynamic bodies up to a mass; being pushed by kinematic ones.
- **Movement from outside** for one step: root motion (F3-068), knockback, wind.
- **`CharacterControls`:** input to movement, seen from the camera or along a side-view axis.

## Non-goals
- Jumping and everything in the air beyond falling (F3-065). Swimming, ladders, crawling, crouching.
- Characters that tip over or ragdolls; capsules that lie down; gravity other than along Y.
- Replacing `CharacterMotor` (planar, F3-028). Ember Shooter keeps it, and it needs no physics.
- Path finding on uneven ground (Phase 5b).

## User-facing behaviour
```json
{ "version": 1, "components": {
    "Model": { "asset": "model.dummy" },
    "CapsuleBody": { "radius": 0.35, "height": 1.7 },
    "CharacterController": { "speed": 5 },
    "CharacterControls": { "moveAxis": "move" } } }
```
| Situation | What happens |
|---|---|
| Slope up to `maxSlope` (50 degrees) | walks at the same speed along the ground, stands without sliding |
| Steeper | cannot climb it; slides down |
| Step up to `stepHeight` (0.35 m) | walks up and down without leaving the ground |
| Edge | walks off and falls; `fallLimit` of the physics applies |
| Platform (F3-063) | moves and turns with it; keeps its speed for the jump or fall |
| Crate up to `pushMass` (80 kg) | pushes it; a heavier one is a wall |
| Wall | slides along it; `wallNormal` says which way it faces |
| Crushed between a platform and a wall | pushed out if possible; otherwise `Crushed` is sent and the game decides |

## API sketch
```java
// Happy path, in a scene's enter()
world().addSystem(new CharacterControlsSystem(world(), context.input(), context.renderer().camera()));
world().addSystem(new CharacterControllerSystem(world(), context.events(), new PhysicsCharacters(physics)));
world().addSystem(new PhysicsSystem(world(), physics));
context.prefabs().spawn(world(), "prefab.hero", 0, 0, 0);

// kit.character
@PublicApi public final class CharacterController {
    public float speed = 5f;                 // m/s along the ground
    public float acceleration = 40f;         // m/s², on the ground
    public float deceleration = 50f;
    public float airAcceleration = 18f;      // steering while falling
    public float turnSpeed = 720f;           // degrees/s; 0 turns at once
    public float gravity = 25f;              // m/s²; games feel better with more than 9.81
    public float maxFall = 25f;
    public boolean keepPlatformSpeed = true; // when leaving a platform
    // written by the system
    public final Vector3 velocity = new Vector3();   // without the platform's
    public boolean grounded;
    public float airTime;                    // seconds since the ground was left
    public int ground = World.NONE;          // the entity stood on
    public final Vector3 groundNormal = new Vector3(0, 1, 0);
    public int wall = World.NONE;
    public final Vector3 wallNormal = new Vector3();
    /** Moves the character by this much in the next step on top of walking; walls and ground still count. */
    public void addMotion(float x, float y, float z);
    /** The same, and walking and gravity pause for the step: root motion, climbing. */
    public void takeMotion(float x, float y, float z, float turn);
}
/** A step of movement in the world, free of any physics library. */
@PublicApi public interface CharacterBackend {
    Class<?> marker();                       // the component a character needs, here CapsuleBody
    void move(int entity, Vector3 velocity, boolean stick, float delta, CharacterMove out);
    boolean fits(int entity, Vector3 feet);  // whether the capsule has room there
    boolean cast(int entity, Vector3 from, Vector3 to, float radius, CharacterHit out);
}
@PublicApi public record Landed(int entity, float speed) { }
@PublicApi public record Crushed(int entity, int by) { }
/** Input for one character; the direction comes from the camera, or from sideAxis in a side view. */
@PublicApi public final class CharacterControls {
    public String moveAxis = "move";
    public final Vector3 sideAxis = new Vector3();   // zero: relative to the camera
    public boolean locked;
}

// ember-physics
/** An upright capsule that the game moves and that slides along everything; its origin is at the feet. */
@PublicApi public final class CapsuleBody {
    public float radius = 0.35f, height = 1.7f;
    public float maxSlope = 50f, stepHeight = 0.35f;
    public float mass = 70f, pushMass = 80f;
    public int layer; public int mask = ~0;
}
@PublicApi public final class Physics {
    /** Moves a CapsuleBody by its velocity for delta seconds and writes what it met into out. */
    public void moveCapsule(int entity, Vector3 velocity, boolean stick, float delta, CapsuleMove out);
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** one prefab and two systems; every field has a default.
- **Names:** "character controller" is the usual word. `CharacterMotor` is the planar one; both say so in their Javadoc.
- **Units and conventions:** metres, seconds, degrees; the entity's position is at the feet, +Z is forward.
- **Per-frame calls:** `move` and `moveCapsule` each step, with `out` objects and no allocation.
- **Cost:** one `moveCapsule` is a few sweeps; S3-02 measured 0.017 ms on the phone in an almost empty scene.
- **Internal state:** the fields under "written by the system" may be read; writing `velocity` is allowed and is how
  abilities work.
- **Misuse:** a character without the backend's marker, or with a `RigidBody` as well, is logged with its name.

## How it works
- **Order in `FIXED`:** abilities, controller, physics. Platforms move inside the physics step (F3-063), so the
  controller asks for the velocity they are about to have, not for the last one.
- **S3-02's trap:** when a platform starts down, Jolt reports the character in the air for single steps. For 0.1 s after
  leaving a platform without a jump, its velocity is kept and the capsule looks further down for it.
- **Turned by a platform:** the platform's spin around Y turns the character and its walking direction.
- **An inner body** (kinematic, in the character's layer) makes rays, zones, hits and `BodiesHit` see the character.
- **Order of systems is checked:** a controller after the `PhysicsSystem` logs a warning once.
- **Root motion into a wall:** `takeMotion` goes through the same sweep, so the feet stop at the wall and the clip runs
  on. A turned character turns the motion with it. This answers what S3-03 left open.
- **`Intent`** (kit.common) steers it as it does `CharacterMotor`, so AI works with both. It gains `jump` and
  `jumpHeld`.

## Data model
Components `CapsuleBody` (`PhysicsComponents`), `CharacterController` and `CharacterControls` (`CharacterKit`). Prefabs,
maps, the schema and the editor know them, and the editor draws the capsule.

## Dependencies
No new libraries. New module `kits/kit-physics` (package `dev.ember3d.kit.physics`) on `kit-gameplay` and
`ember-physics`: `settings.gradle`, the module check, the ArchUnit rules and `PROJECT_STRUCTURE.md` gain it. A game that
uses it gets minSdk 29 from the build, as with `ember-physics` itself.

## Lifecycle/resource ownership
The capsule and its inner body are made with the component and go with it or the entity. They belong to the physics
scene, as bodies do.

## Error handling
Logged once with the entity's name: sizes not above 0, `height` below twice the radius, `maxSlope` outside 0 to 89, a
`stepHeight` above half the height, both `CapsuleBody` and `RigidBody`, `CharacterMotor` beside `CharacterController`.
Movement that is not finite throws, naming the call.

## Performance considerations
On the phone, release build: 20 characters walking on the yard's ground among 200 bodies at most 1 ms a step. No garbage
per step in Java.

## Worked example
`demo-physics`' "Works" scene gets a character that can be walked over the bridge, the lift, the ferry and the wheel,
with a simple follow of the orbit camera. The full cameras come with F3-066.

## Acceptance criteria
1. Walks up 45 degrees and not 60; takes 0.2 and 0.35 m steps and not 0.5; stands still on 30 degrees for 60 s.
2. Walks down slopes and stairs at full speed without leaving the ground.
3. Stays within 2 cm of its place on a ferry, a lift in both directions and a turning wheel, each at the default
   acceleration of F3-063; turns with the wheel.
4. Keeps a platform's speed when it walks off, and when the platform starts down.
5. Pushes a crate of 60 kg, is stopped by one of 200 kg, and does not tip or shoot crates away.
6. Slides along walls and into corners without shaking (less than 1 mm of movement a step at rest).
7. `takeMotion` along a wall and into it keeps the character outside the wall, at any facing.
8. Zones, rays and hits see the character; `Landed` comes once per landing with the speed; `Crushed` as described.
9. The same tests for walking, falling and steering pass with a plain test backend, without physics.
10. `CharacterMotor` and Ember Shooter are unchanged: their tests pass untouched.
11. The character can be walked through "Works" on desktop and phone, and the budget holds. `gradlew build` passes.

## Tests
`ControllerTest` with a flat test backend (9); in `kit-physics`, headless with the real natives: `SlopeAndStepTest` (1,
2), `PlatformRideTest` (3, 4), `PushTest` (5), `WallTest` (6, 7), `CharacterEventTest` (8). By hand: 11.

## Risks/open questions
1. **Two character components,** one planar and one with physics. **Proposed: yes.** One class for both would carry the
   other's fields, and games without physics would pay for them.
2. **`kit.character` with a backend interface** instead of putting everything into `kit-physics`. **Proposed: yes,** as
   Ember2D did: the feel is tested without physics.
3. **Being crushed** only sends an event. **Proposed: yes;** the demos take a life.
4. **Two characters** do not push each other in Jolt's character class. They meet through their inner bodies; if that
   shakes, they are kept apart as `Swarm` does it. To be tried first.
5. **Small triangles:** the capsule may catch on inner edges of a mesh ground. Jolt has an option against it, which is
   to be measured on the yard's ground.

## Implementation notes (2026-12-17)
The proposals under "Risks/open questions" are approved with the spec. Criteria 1 to 10 are met by tests with the real
physics; criterion 11 on the desktop, and on the phone as described below. Screenshot: `F3-064-works.png`.

**Measured** ("Measure" in "Works": 20 characters that walk about among 200 crates, barrels and balls on the yard's
ground; the desktop figures come from a dev build)

| | Desktop | Phone, release (3 runs) | Budget on the phone |
|---|---|---|---|
| 20 characters, a step | 0.28 ms | 0.63, 0.75, 0.72 ms | 1 ms |
| The 200 bodies, a step | 0.41 ms | 0.78, 0.98, 0.98 ms | |

- **No growth, no garbage:** 2000 scenes with 20 capsules each left the process as large as it was (`CapsuleTest`), and
  so did runs of 8000. A step allocates nothing.
- **Riding is exact:** the place on a lift at 2, 6 and 12 m/s, a ferry and a wheel does not change measurably. A
  character on a crate that rides a lift is within 3 cm of the crate, as loose bodies lag a little themselves.
- **"Works"** has the character (`prefab.walker`), stairs to the bridge, a ramp down from it, and the ferry docks at the
  tower now. `WorksWalkTest` walks the real map without a window: stairs, bridge and ramp; the doors; lift, tower and
  ferry. On the desktop it was also steered by keys, and played from the map editor (F5).
- **On the phone** in release: walking with the stick, and the measurement. The way over the stairs and the lift was not
  walked by hand there.
- **Risk 4** (two characters): they stop at each other's inner bodies and do not shake. **Risk 5** (inner edges of a
  mesh): with the library's option on, the speed and height over a mesh of half-metre cells stay within 3 mm a step.

**How it differs from "How it works"**
- **No 0.1 s window when a platform starts down.** The platforms are moved and their speed is set before the first
  character moves in a step (`Physics.moveCapsule`), so the character has the coming speed, not the last one. The part of
  a move that goes down with a platform leaves that platform out, as it is still in the way then.
- **An edge is no steep ground.** The round end on the edge of a step touches it like a slope. A ray behind the edge
  looks whether what is there can be stood on; without it the character left the ground on every stair.
- **Pushing is our own,** not the library's, which would push any mass: a body up to `pushMass` gets the character's
  speed by an impulse at the height of its centre, so it does not tip over.
- **Loose bodies do not push the character.** The library would move it out of the way of any thrown ball, and no hit
  would be reported. Now they hit it, bounce off and send `BodiesHit`. Platforms push it as described.

**Additions to the sketch**
- `CharacterController`: `moveX`, `moveZ`, `faceX` and `faceZ` (as in `CharacterMotor`), `platformVelocity`, `yaw`.
- `Physics`: `moveCapsule`, `capsuleFits`, `hasCapsule` and `hasSystem`. `awakeCount` counts every capsule, as its inner
  body never sleeps; `bodyCount` does not.
- `takeMotion` is in the character's own space (+Z is forward), as root motion is (F3-068); `addMotion` in the world's.

**Known limits**
- A heavy body that is thrown at a character stops at it as at a wall. Games that want it knocked over use `BodiesHit`
  and `addMotion`.
- A character does not turn over or lean; on a platform that tilts it stays upright.

**Repaired 2026-12-17, after the developer's run of F3-071:** a character that stopped on the edge of a step could not
go up any more; sideways and back still worked. From a stand the way of one step is 2 cm, and the library climbs only
where the round end comes off the steep edge, up to 8 cm on. `SceneCapsules` now tries that way when the short one is
refused. `SlopeAndStepTest.itGoesOnFromEveryPlaceOnStairs` stops every 2 cm on four kinds of stairs; all four failed
before. The older test only ran over stairs without stopping.
