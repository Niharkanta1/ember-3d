# F3-063 — Joints and moving platforms

- Status: Implemented (2026-12-16), approved the same day
- Phase: 5
- Module / package: `ember-physics`, `ember-core` (`ember.scene3d`), `demos/demo-physics`
- Depends on: F3-060, F3-061, F3-062 (physics), F3-021 and F3-057 (levels and maps)
- Tasks: I3-730

## Goal
Doors swing, bridges hang, plates give way and platforms travel, all set up in the level or map without code. Games can
ask how far a door is open, stop a lift and hear when it arrives.

## Scope
- **`Joint`,** a component that holds a body to another one or to the world: `FIXED`, `HINGE`, `SLIDER` and `DISTANCE`,
  with limits, friction and a spring that brings it back.
- **`PathMover`,** a component that moves a kinematic body: there and back, or along a path of points, with waits,
  smooth starts and stops, and steady turning.
- **`PathPoint`,** a component that makes a level node or map object a point of a path.
- **Names inside one level:** `Level.of` finds the level an entity came from, so a door in a room that was placed ten
  times finds its own frame.
- **Drawing** of joints and paths in the editor and the running game, through F3-062's `ComponentDrawing`.
- **`demo-physics`:** a third scene made in a map.

## Non-goals
- Motors, gears, pulleys and joints that break under a load. A game can remove a `Joint` at any time.
- Cone and twist joints: they belong to ragdolls (GD3-002, Phase 5b). Vehicles.
- Curved paths: the way between two points is straight. glTF does not carry Blender's curves.
- Platforms that stop for what is in their way. A kinematic body pushes through; a game that needs it sets `running`.
- The character on a platform (F3-064) and one-way platforms (F3-065).
- A picker for names in the editor: names are typed. New fields in the Blender add-on: it reads the component schema.

## User-facing behaviour
**A door in a map,** hinged to the world at its left edge, that closes by itself:
```json
{ "name": "door", "model": "model.door", "position": [2, 0, 0], "body": "box",
  "set": { "RigidBody.type": "DYNAMIC", "Joint.type": "HINGE", "Joint.anchor": [-0.5, 1, 0],
           "Joint.min": -100, "Joint.max": 100, "Joint.spring": 0.5 } }
```
**The same in Blender,** with an empty as the hinge, so that no numbers need to be worked out. The empty's place is the
anchor, and its own Y axis (Blender's Z) is the axis:
```text
Door       body = box     RigidBody.type = DYNAMIC
Door.hinge Joint.type = HINGE    Joint.body = Door    Joint.min = -100    Joint.max = 100
```
**A lift** and **a platform along a path:**
```json
{ "name": "lift", "prefab": "prefab.platform", "position": [0, 0, 4],
  "set": { "PathMover.by": [0, 3, 0], "PathMover.speed": 2, "PathMover.wait": 1 } },
{ "name": "ferry", "prefab": "prefab.platform", "position": [6, 1, 0], "set": { "PathMover.path": "ferry" } },
{ "name": "ferry-1", "position": [6, 1, 8], "set": { "PathPoint.path": "ferry", "PathPoint.order": 1 } },
{ "name": "ferry-2", "position": [12, 3, 8], "set": { "PathPoint.path": "ferry", "PathPoint.order": 2 } }
```

| `Joint.type` | What stays possible | `min` and `max` |
|---|---|---|
| `FIXED` | nothing | not used |
| `HINGE` | turning around `axis` | degrees from the start; -180 to 0, and 0 to 180 |
| `SLIDER` | sliding along `axis` | metres from the start; `min` at most 0, `max` at least 0 |
| `DISTANCE` | everything, at this distance between the two anchors | metres; `min` 0 makes a rope |

With `min` and `max` both 0 a hinge turns and a slider slides without limits, and `DISTANCE` keeps the distance it
starts with.

- **Who is held:** the entity's own body, or the one named by `Joint.body` when the entity has no `RigidBody`. This
  second form also gives one body several joints, such as the planks of a bridge.
- **To what:** the body named by `Joint.to`; without it the world.
- **Joined bodies pass through each other,** as a door overlaps its frame; `collide` changes that. Everything else they
  meet as before.
- **The pose at the start is the zero** of limits and spring. It is kept when the body is made anew by `refresh`.
- **A platform starts where it stands.** That is its first stop; the points follow by `order`.

## API sketch
```java
// Happy path: nothing new in code. PhysicsSystem moves the movers and makes the joints.

/** Holds a body to another one, or to the world. */
@PublicApi public final class Joint {
    public enum Type { FIXED, HINGE, SLIDER, DISTANCE }
    public Type type = Type.HINGE;
    /** The body that is held, by name, when this entity has no RigidBody itself. */
    public String body;
    /** The name of what it is held to, in the same level; null: the world. From code use other. */
    public String to;
    /** Like {@link #to}, set from code; wins over it. */
    public EntityRef other;
    /** Where the joint sits, in this entity's space, in metres; the entity's scale applies. */
    public final Vector3 anchor = new Vector3();
    /** DISTANCE: the other end, in the space of the body it is held to; held to the world, in this entity's. */
    public final Vector3 toAnchor = new Vector3();
    /** HINGE and SLIDER: the direction in this entity's space. */
    public final Vector3 axis = new Vector3(0, 1, 0);
    public float min;
    public float max;
    /** HINGE: newton metres, SLIDER: newtons, that resist moving; 40 slow a heavy door down. */
    public float friction;
    /** HINGE and SLIDER: how quickly it returns to the start, in swings per second; 0: it does not. */
    public float spring;
    /** 1 comes back without swinging past, 0 swings for long. */
    public float damping = 1f;
    /** Whether the two bodies can touch each other. */
    public boolean collide;
}

/** Moves a KINEMATIC body. The body carries what stands on it. */
@PublicApi public final class PathMover {
    public enum Mode { BACK_AND_FORTH, LOOP, ONCE }
    public Mode mode = Mode.BACK_AND_FORTH;
    /** There and back by this many metres, in the directions of the entity's start pose; used without a path. */
    public final Vector3 by = new Vector3();
    /** Goes to the PathPoints with this path name, in the same level. */
    public String path;
    /** Whether it takes over the rotation of the points as well. */
    public boolean turn;
    public float speed = 2f;             // m/s
    public float acceleration = 5f;      // m/s², where it starts and stops; above 8 things lift off
    public float wait;                   // seconds at each point
    /** Degrees per second around its own X, Y and Z, beside the way; alone for a wheel. */
    public final Vector3 spin = new Vector3();
    /** False: slows down and stands. The game may change it at any time. */
    public boolean running = true;
    /** Stops at every point and sets running to false, until the game sets it again: a lift with a button. */
    public boolean onCall;
    /** Seconds into the round trip; moves on by itself. Set it to start part of the way, and keep it when saving. */
    public float time;
}

@PublicApi public final class PathPoint {
    public String path;
    public int order;
    /** Seconds to wait here; below 0: the mover's own wait. */
    public float wait = -1f;
}

/** A mover reached a point, 0 being its start. On the event bus of Physics. */
@PublicApi public record PathMoverArrived(int entity, int point) { }

@PublicApi public final class Physics {
    /** HINGE: degrees from the start; SLIDER: metres from the start; DISTANCE: metres; FIXED: 0. */
    public float getJointPosition(int joint);
    /** As today, and now also makes the entity's joint and mover anew from their components. */
    public void refresh(int entity);
}

// ember.scene3d
@PublicApi public final class Level {
    /** The level whose load made the entity, or null. */
    public static Level of(World world, int entity);
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** components in data only; a lift is one field (`PathMover.by`), a door three or four.
- **Names:** hinge, slider, fixed and distance as in other engines. `PathMover` rather than "platform", as it
  also moves doors and wheels. (`Mover`, its name in the approved text, belongs to `ember.collision` already.)
- **Units and conventions:** metres, degrees, seconds; `min`, `max` and `getJointPosition` count from the start pose.
- **Per-frame calls:** only `getJointPosition`, without allocation. Stepping joints and movers allocates nothing, apart
  from the event when a mover arrives.
- **Cost:** joints and paths are read when they are made; `refresh` says so already.
- **Internal state:** none handed out. `PathMover.running` and `time` are read every step, the other fields once.
- **Misuse:** see "Error handling".

## Data model
- Three more components in `PhysicsComponents`, so prefabs, maps, glTF properties, the schema and the editor know them.
- `LevelNode` keeps its level in a field that is not public; nothing is written to files.
- Maps stay at version 1. An object without `prefab`, `model` or `spawn` is allowed today and makes a good path point.

## How it works
- **Names** are looked up with `Level.of(...).find(name)`, for entities made by code with `World.findByName`. World
  names alone do not work: a room used twice has two doors called "door", and the world knows the last one only.
- **The editor loads map objects one at a time,** so its drawing looks in the whole world, which holds one map.
- **Joints are made after the bodies** of the same step, and removed before either body goes. When a body is made anew,
  its joints are too, from the frames kept since the start.
- **Passing through each other:** one table of pairs in the library's group filter. It starts with room for 1024 joined
  bodies (64 KB) and is replaced by a larger one when needed.
- **A spring keeps its body awake** until it has moved less than 1 degree or 1 cm in two seconds. Without this a slow
  door falls asleep half open (see below). A door held open by a crate sleeps too, and wakes when the crate is taken.
- **A mover follows a timetable:** way, waits and braking distances give its place for each moment. So it never drifts,
  `time` is all a saved game needs, and platforms with the same numbers stay in step. `running = false` slows the clock
  down with the same acceleration.
- **Movers run first in `Physics.step`,** so the order of systems cannot be wrong.

**Tried before writing this** (2026-12-16, desktop; the trial code is removed):

| | Result |
|---|---|
| Hinge to the world, limits ±90, pushed | stops at 90.9 degrees, then sleeps after 1.2 s |
| The same hit with 5000 Ns, far more than a blast | 97.9 degrees for a moment |
| Door made anew while open 60 degrees, with its first frames | still 60; the limits stay where they were |
| Spring of 0.5 swings a second, as it is | **falls asleep 38 degrees open** |
| The same kept awake by the rule above | closes to 0.1 degrees |
| Friction 10 on a door of 80 kg turning at 90 degrees/s | stands after 10 degrees |
| Rope of 2 m, a ball falling into it | 2.06 m at most |
| Bridge of 20 planks, empty / with 500 kg | gaps of 2 / 4 cm; sleeps |
| Joined bodies in the group filter | pass each other; still meet bodies inside and outside the table |
| 200 moving doors | 0.24 ms a step; making them 1.1 ms |
| 200 000 joints made and removed | process 1 MB larger |
| Crate on a lift that starts and stops at once, 2 / 4 m/s | **flies up 0.2 / 0.9 m** |
| Crate on a lift of 4 m/s with acceleration 5 / 8 | stays on: 1 / 6 mm |
| Crate on a ferry of 4 m/s with acceleration 5 / 8 | slips 3 mm / 9 cm |

Hence the default of 5 m/s² and no setting for an instant start other than a high number.

## Dependencies
No new libraries. `ember-physics` uses `ember.scene3d`, part of `ember-core`, for `Level.of`.

## Lifecycle/resource ownership
- A joint ends with its component, with its entity or with either body. The other body wakes.
- The library counts joints: the scene holds one reference, and removing it frees the joint. Tested as bodies are.
- A mover's timetable is plain numbers. After `Level.unload` nothing is left.

## Error handling
Logged once with the entity's name; the joint or mover is left out and the body stays:
- `Joint.to` or `Joint.body` names nothing in the level, or something without a body, or a zone;
- no body is held (no `RigidBody` and no `Joint.body`), or both are given;
- neither body is `DYNAMIC`, or a body is joined to itself;
- limits outside the table above, `min` above `max`, an axis of length 0, numbers that are not finite;
- `friction` or `spring` below 0;
- `PathMover` on a body that is not `KINEMATIC`, or without a body;
- `PathMover` without `by`, `path` or `spin`; a path without points; two points with the same `order` (both named);
- `speed` or `acceleration` not above 0.

`getJointPosition` for an entity without a joint throws, naming the reason, as `getMass` does without a body.

## Performance considerations
On the phone, release build:
- 100 moving doors at most 2 ms a step; asleep they cost nothing;
- 100 joints made in at most 10 ms while loading;
- 100 movers at most 0.3 ms a step besides their bodies.

`JointTest` and `PathMoverTest` check that stepping allocates nothing; "Measure" in the demo gives the phone's numbers.

## Worked example
`demo-physics` gets a third scene, "Works" (key L goes round the three), from `maps/works.map.json` on the yard's
ground: a swinging double door that closes, a hanging bridge over a gap between two blocks, a lamp on a rope, a spring
plate, a lift, a ferry on a path with three points, and a turning wheel. Crates stand on the platforms; balls can be
thrown at everything. The lift is on call: the button "Lift" sends it. F2 opens the map, F5 plays it.

## Acceptance criteria
1. Each joint type allows only the movements in its table, within 2 degrees or 5 cm under the demo's blast.
2. A door hit by a ball swings, stops at its limit and falls asleep; with `spring` it closes to within 1 degree.
3. The same door works as a map object with `anchor`, and as a glTF node with an empty as its hinge.
4. A level placed twice and turned has its joints and paths each in its own copy.
5. Joined bodies do not touch each other unless `collide`; both still meet all others.
6. `refresh`, removing the component, destroying either body and `Level.unload` leave nothing behind. Limits stay where
   they were after `refresh`.
7. A crate stays on a lift (up and down) and on a ferry at 4 m/s with the default acceleration, slipping less than 5 cm.
8. All modes, waits, `turn`, `spin`, `onCall` and `running` do what they say; `PathMoverArrived` comes once at each
   point.
9. A mover with a saved `time` goes on from the same place; after an hour it is where the timetable says, within 1 cm.
10. Every problem under "Error handling" gives its message with the entity's name.
11. The editor and the running game draw joints (anchor, axis, limits, line to the other body) and paths with their
    points; changing a point or a limit shows at once.
12. The "Works" scene runs on desktop and on the phone, and the budgets hold.
13. `gradlew build` passes, the Android API check included; tests of F3-060 to F3-062 pass untouched.

## Tests
- `ember-physics`, headless with the real natives: `JointTest` (1, 2, 5, 6), `JointLevelTest` (3, 4), `PathMoverTest`
  (7, 8, 9), `JointMisuseTest` (10), `JointDrawingTest` (11); more in `LifecycleTest` (joints do not grow the process).
- `ember-core`: `LevelTest` for `Level.of`, also after `unload` and with entity numbers used again.
- By hand: 11 in the editor, 12.

## Risks/open questions
1. **Motors are left out.** **Proposed: yes.** Movers drive platforms, wheels and gates, and springs close doors. A
   motor is a small addition when a game needs a driven body that can be blocked.
2. **Straight paths only.** **Proposed: yes.** More points make a curve good enough for a platform, and they can be
   moved in the map editor.
3. **The start pose is the first stop** of a path, rather than the first point. **Proposed: yes:** the editor then shows
   the platform where it begins, and nothing jumps when the game starts.
4. **Crushing:** a platform that presses a body against a wall pushes into it. The character of F3-064 has to decide
   what that does; a game can ask `BodiesHit` or `overlapBox` today.
5. **Saved doors:** a game that saves an open door must load the level first and then place the door, as the zero is the
   pose in the level. The guide will say so.
6. **The phone's times** are estimates from F3-060's ratio between desktop and phone, until "Measure" has run there.

## Implementation notes (2026-12-16)
The three proposals under "Risks/open questions" are approved with the spec. All criteria are met on the desktop and
on the phone except the limit in criterion 1 (below). Screenshots: `F3-063-works.png` (the running demo after a blast, with its joints and ways drawn) and
`F3-063-editor.png` (a door's hinge and its limits in the map editor).

**Measured** ("Measure" in "Works"; the desktop figures come from a dev build)

| | Desktop | Phone, release (3 runs) | Budget on the phone |
|---|---|---|---|
| 100 doors swinging, a step | 0.14 ms | 0.33 to 0.34 ms | 2 ms |
| Making 100 joints | 0.59 ms | 2.0 to 2.4 ms | 10 ms |
| 100 movers, a step besides their bodies | 0.008 ms | 0.023 to 0.028 ms | 0.3 ms |

- **No growth:** 800 scenes with 40 joints each, some made anew and some destroyed, left the process as large as it was
  (`LifecycleTest`). Stepping doors and movers allocates nothing.
- **Checked by running it** on the desktop: the blast opens the doors and they close; the lift by key E; the ferry with
  its three points; the wheel; the map opened in the editor and played with F5.
- **On the phone** in release: the blast, the lift by its button, the ferry and the wheel; a step of the whole scene takes
  0.6 to 0.9 ms.

**Deviations**
- **The component is called `PathMover`,** not `Mover` as in the approved text, and its event `PathMoverArrived`:
  `ember.collision` has a component `Mover`, and data names components by their simple names.
- **Criterion 1, limits under a blast:** the library notices a limit when it is passed. A door hit at about 1000 degrees
  a second goes up to 8 degrees too far for at most 3 steps, then stands at its limit. A rope stretched by a fall of 2 m
  is up to 12 cm longer for less than 5 steps. Ordinary hits stay within the 2 degrees and 5 cm.
- **Friction:** the trial's figure in "How it works" was misleading, as most of the turning was lost before friction
  worked. By the numbers, 40 Nm stop a door of 80 kg from 90 degrees a second within about 50 degrees; the Javadoc says
  so. With a spring the library does not use friction.
- `DISTANCE` whose two ends are at the same place and that has no `max` is refused, as it would have nothing to keep.
- With `turn`, a way counts as at least the angle in radians times 1 m, so a gate can also turn in place.
- A `KINEMATIC` zone (trigger) can have a `PathMover` too.
- The test for `Level.of` is in `LevelLoaderTest`; there is no `LevelTest`.
- `LifecycleTest` for levels (F3-062) began to count after 200 levels, while Java itself still grows, and failed in
  some runs. It now counts from 600 to 1400. A run of 3000 levels did not grow, with and without this task's code.

**Known limits**
- A joint that ended because its other body went stays ended until its entity is refreshed or gets a new `Joint`.
- The ways of movers are in the world's space; a parent that moves does not take them along.
- Two crates on each other tip over on a ferry that starts with 5 m/s², as they would in life. The demo's ferry uses
  2.5.
- The hinge as an empty was tried with a glTF file written by a script, not with one from Blender.
