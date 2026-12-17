# F3-065 — Platformer abilities

- Status: Implemented 2026-12-17; the feel (criterion 11) is open for the developer's judgement
- Phase: 5
- Module / package: `kit-gameplay` (`kit.character`), `kit-physics`, `ember-physics` (one-way bodies)
- Depends on: F3-064; Ember2D's F-015 as the model for the feel
- Tasks: I3-750

## Goal
Jumps that feel right and the moves around them: double jumps, wall slides and wall jumps, hanging on ledges and
climbing up. Each is a component that can be used alone, in a platformer or in the physics shooter.

## Scope
- **`Jump`:** height, coyote time, buffering, lower jumps when the button is released early, jumps in the air.
- **`WallMoves`:** sliding down walls and jumping off them.
- **`LedgeGrab`:** catching a ledge, hanging, letting go, jumping off and climbing up.
- **One-way bodies:** platforms that can be jumped through from below and dropped through.
- **Events and state** for sound, particles and animation.
- **`JumpReach`:** how high and how far a character gets, for level builders and tests.

## Non-goals
- Dashes and dodges in 3D, gliding, grappling, swimming, ladders, running along walls. A game adds its own ability the
  way the built-in ones work (below).
- Moving sideways while hanging. Hanging on moving or turning platforms that tilt.
- Climbing with root motion: the kit moves the character; F3-068 lets a game use a clip's motion instead.
- One-way platforms for other bodies: crates land on them from above and from below they are blocked, as by any body.

## User-facing behaviour
```json
"CharacterController": { "speed": 6 },
"Jump": { "height": 2.2, "airJumps": 1 },
"WallMoves": { },
"LedgeGrab": { }
```
| Ability | What the player does | What happens |
|---|---|---|
| `Jump` | presses jump | rises `height` metres; released early, at least `minHeight` |
| | presses up to 0.1 s after walking off, or 0.12 s before landing | jumps all the same |
| | presses in the air | jumps again while `airJumps` are left; landing, walls and ledges give them back |
| `WallMoves` | pushes towards a wall while falling | slides at `slideSpeed` |
| | presses jump at a wall | jumps up and away; the stick towards the wall is ignored for 0.15 s |
| `LedgeGrab` | falls past an edge while moving towards it | hangs; feet and hands are placed by the capsule |
| | pushes forward or jump / back or drop | climbs up in `climbSeconds` / lets go |
| One-way body | jumps from below / presses drop on it | passes through / drops through |

## API sketch
```java
// Happy path: components only. CharacterControllerSystem runs them.

@PublicApi public final class Jump {
    public String action = "jump";          // an action in input.json; Intent.jump works too
    public float height = 1.6f;             // metres, from the feet
    public float minHeight = 0.6f;          // when released at once
    public int airJumps;
    public float airHeight = 1.3f;
    public float coyote = 0.1f;             // seconds
    public float buffer = 0.12f;            // seconds
    public float fallGravity = 1.5f;        // gravity is this many times stronger on the way down
    /** Starts a jump from code, whether or not the character stands: a spring plate. */
    public void launch(float height);
}
@PublicApi public final class WallMoves {
    public boolean slide = true, jump = true;
    public float slideSpeed = 2.5f;
    public float jumpHeight = 1.6f;
    public float jumpAway = 5f;             // m/s away from the wall
    public float lock = 0.15f;              // seconds
    public float maxTilt = 15f;             // degrees a wall may lean
    public int mask = ~0;
    public boolean sliding;                 // written by the system
}
@PublicApi public final class LedgeGrab {
    public float reach = 0.45f;             // metres in front of the capsule
    public float hang = 1.45f;              // the edge is this far above the feet
    public float climbSeconds = 0.5f;
    public int mask = ~0;
    public boolean hanging, climbing;       // written by the system
    public float progress;                  // of the climb, 0 to 1
}
@PublicApi public record Jumped(int entity, Kind kind) { public enum Kind { GROUND, COYOTE, AIR, WALL, LEDGE, LAUNCH } }
@PublicApi public record LedgeGrabbed(int entity, int ledge) { }

public final class CharacterControls { public String dropAction = "drop"; }   // may be missing in input.json
public final class Intent { public boolean drop; }    // a one-step request, as jump

/** What a character can reach, from its components. */
@PublicApi public final class JumpReach {
    public static JumpReach of(CharacterController c, Jump jump);
    public float distance(float heightDifference);      // metres on the ground plane, below 0 when out of reach
}

// ember-physics
public final class RigidBody { public boolean oneWay; }   // characters pass from below; not for DYNAMIC bodies
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** adding `Jump` gives a good jump; the others are off until added.
- **Names:** what the player does. `kit.character` may use these genre words; `ember-core` may not and does not.
- **Units and conventions:** heights in metres and times in seconds, not speeds and ticks as in Ember2D: a level builder
  thinks "this ledge is 2 m up".
- **Per-frame calls:** inside the system, without allocation.
- **Cost:** a ledge search is two short sweeps and a ray, only while falling towards something.
- **Internal state:** timers are not public; `sliding`, `hanging`, `climbing` and `progress` are for reading.
- **Misuse:** see "Error handling".

## How it works
- **Order each step:** ledge, wall, jump, then walking. The first that takes the step wins, so a jump at a ledge climbs
  and does not double jump.
- **Speed from height:** `sqrt(2 × gravity × height)`, corrected for the fixed step so that the highest point is within
  1 cm of `height`.
- **Early release** lowers the upward speed so that the jump ends at the height reached or `minHeight`, whichever is
  more.
- **A platform's speed** is added to the jump (`keepPlatformSpeed`, F3-064); its upward part only when it rises.
- **A ledge** is found with a capsule sweep forward at the height of the hands, a ray down onto the top, and a check
  that the standing capsule fits there. A top steeper than `maxSlope` is no ledge. The body it belongs to carries the
  hanging character.
- **A one-way body** is left out of the character's movement while its feet are below the top, while it rises, and for a
  moment after dropping through. The library asks for each body through the body filter that `SceneCapsules` already
  hands to every move.
- **A game's own ability** is a system before the controller that reads the state and writes `velocity`, or calls
  `takeMotion`.

## Data model
Three components in `CharacterKit`, one field in `RigidBody`, one each in `Intent` and `CharacterControls`.

## Dependencies
No new libraries. `kit.character` uses `CharacterBackend` (F3-064) only.

## Lifecycle/resource ownership
Plain data; nothing to free. When the body of a ledge goes, the character falls.

## Error handling
Logged once with the entity's name: `Jump`, `WallMoves` or `LedgeGrab` without `CharacterController`; heights, times or
speeds below 0; `minHeight` above `height`; `hang` above the capsule's height; an action missing from `input.json` (with
the ones there are); `oneWay` on a dynamic body.

## Performance considerations
On the phone, release build: 20 characters with all abilities at most 1.5 ms a step (F3-064 alone: 1 ms).

## Worked example
The "Works" scene's character gets all abilities, and a corner of the map a wall shaft, a ledge and one-way boards.

## Acceptance criteria
1. A jump reaches `height` within 2 cm, at 30, 60 and 120 steps a second; released at once, `minHeight` within 5 cm.
2. Coyote time and buffering work up to their times and not one step longer. No second jump from one coyote window.
3. Air jumps are counted and given back by the ground, a wall jump and a ledge.
4. A shaft of 2.5 m can be climbed with wall jumps; one wall alone cannot be climbed.
5. A ledge is caught between 1 and 2 m above the last foothold, hung on for any time, climbed and let go; not caught
   when there is no room to stand, when the top is too steep, or when moving away.
6. Hanging on a platform of F3-063 works while it moves and while it starts and stops.
7. One-way bodies: through from below, standing on top, dropping through, riding one that moves.
8. Each ability works alone, and with each of the others.
9. `JumpReach` agrees with jumps made by the character within 5 cm for height differences from -3 m to +1.5 m.
10. Events come once each, with the right kind.
11. The moves can be played on desktop and phone with keyboard, gamepad and touch; the developer judges the feel.
12. `gradlew build` passes; F3-064's tests pass untouched.

## Tests
`JumpTest`, `WallMovesTest`, `JumpReachTest` with the flat test backend (1 to 4, 9, 10); in `kit-physics` `LedgeTest`
(5, 6), `OneWayTest` (7), `AbilitiesTogetherTest` (8). By hand: 11.

## Risks/open questions
1. **The feel** cannot be tested by numbers alone. The defaults are Ember2D's converted to metres; the developer's
   judgement in criterion 11 decides.
2. **No ledge clips:** the KayKit dummy has clips for jumping and landing but none for hanging and climbing.
   **Proposed:** the kit works without them, and the demos get two simple clips made with a Blender script from the
   dummy's own poses (F3-070). Nothing is downloaded.
3. **Ledges on uneven ground** (the yard's hills) may be caught where none is meant. `mask` can leave the ground out;
   criterion 5's angles are the first guess.
4. **A dash** is left out, as F3-028's dodge exists for the planar character. **Proposed: yes,** unless a demo needs it.

## Notes for the implementer (2026-12-17)
Read "Handing over" under Phase 5 in `IMPLEMENTATION_PLAN.md` first.

**What F3-064 gives**
- `CharacterControllerSystem.process` is the place for the abilities: after the `Intent` is read, before `steer`.
  Writing `velocity.y` above 0 leaves the ground by itself, and `leave` adds a platform's rise. `steer` applies the
  gravity; `fallGravity` goes there.
- `CharacterBackend.cast` and `fits` are enough to find a ledge. `c.wall` and `c.wallNormal` tell of a wall that is
  touched; whether they stay steady during a slide is to be checked, else a short sweep is needed.
- `takeMotion(x, y, z, turn)` is in the character's own space and replaces walking **and falling** for one step.
  Hanging is a `takeMotion` of 0 every step, climbing one of the way for the step.
- `SceneCapsules` already leaves one body out of a move (`lower`, for a platform that goes down). One-way bodies can
  use the same filter. The inner body of the capsule is not part of it: check that it does not touch the board either.

**Settled here, as the sketch left it open**
- **The jump key:** the controller's system has no `Input`. `CharacterControlsSystem` (phase `INPUT`) reads
  `Jump.action` and `dropAction` and writes `Intent.jump`, `jumpHeld` and `drop`, or without an `Intent`
  package-private fields. A press is kept until a fixed step has taken it, as a frame may have none or several.
- **Drop** lets go of a ledge and drops through a one-way body. With `sideAxis` set, the stick held down with jump
  drops through too, and the stick down alone lets go of a ledge.
- **A ledge that moves:** `CharacterBackend` gets `boolean speedAt(int entity, Vector3 point, Vector3 out)`, fulfilled
  by `PhysicsCharacters` with the body's velocity and spin. Platforms have their speed for the step only once the first
  character moved (`Physics.prepare`); the first step of a start is the case to test.
- **`oneWay`** is also a field in the component schema, so the editor and levels show it with no further work; check
  it.

**To read:** Ember2D's `kits/kit-platformer` (`PlatformerSystem`, `JumpReachability` and their tests) and
`documents/specs/F-015-PLATFORMER.md`, in `D:\Coding\AI\ember-2d`. It is read only, and its units are ticks and speeds.

**Tests:** the flat backend is `ControllerTest.Flat` in `kit-gameplay`; move it to a class of its own for the new
tests. With real physics: `Ground` and `CharacterMoves` in `kit-physics`. `CharacterAllocationTest` gets the abilities.
The demo's map is `works.map.json`; `WorksWalkTest` walks it and must still pass.

## Implementation notes (2026-12-17)
Criteria 1 to 10 and 12 are met by tests: jumps, walls and `JumpReach` on the flat backend; ledges, one-way bodies and
everything together with the real physics. Criterion 11: "Works" has a shaft, its edge and two boards; on the phone in
release the touch button "Jump" was tried, not the gamepad, and how it feels is for the developer to judge.
Screenshot: `F3-065-works.png`.

**Measured** ("Measure" in "Works", release build on the phone: 20 characters with all abilities that run and jump among
200 bodies, walls and boards, 38 % of the time in the air): 0.74, 0.65 and 0.63 ms a step, budget 1.5 ms. A character
in the air costs less than one that walks. A step allocates nothing.

**How it differs from the sketch**
- `CharacterBackend` got `radius`, `height`, `maxSlope`, `dropThrough`, `hold` and `follow`, and a `move` that goes
  through one body. `hold` and `follow` keep a place in the space of a body: adding only the body's velocity each step
  drifts on ledges that turn. The ledge itself is left out of the move, as it is moved after the characters.
- **Walls:** the speed away from the wall is kept while the steering is locked; without it one wall alone could be
  climbed. A wall still counts for 0.1 s after it was touched. The same wall gives air jumps back once only.
- **Ledges:** forward climbs only after the stick was let go once since the edge was caught, otherwise running at a
  ledge would always climb; jump climbs at once. Pulling back and jumping together jumps off (`LEDGE`). Where the wall
  under the edge leans forward, the character hangs a little farther out.
- **Running up a steep hill** (8 m/s at 44 degrees) the ground rises as fast as a jump; touching it while the jump still
  rises is no landing.
- An unknown action in `input.json` is now reported with the ones there are (`Input.actionInputs`).

**Known limits**
- One-way bodies are meant to be flat boxes; what counts is the highest point. They cannot be stepped onto from the side.
- `JumpReach` covers one jump from the ground, not air jumps.
- No clips for hanging and climbing yet (risk 2, F3-070).
