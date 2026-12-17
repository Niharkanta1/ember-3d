# F3-066 — Follow and side-view cameras

- Status: Implemented 2026-12-17
- Phase: 5
- Module / package: `ember-core` (`ember.camera`), `kit-physics`
- Depends on: F3-019 (camera rigs), F3-061 (sphere casts), F3-064
- Tasks: I3-760

## Goal
A camera behind a character that the player can turn and that does not go through walls, and a camera from the side that
shows where a platformer's hero is going.

## Scope
- **`FollowCamera`** and its system: turns around a target with stick, mouse or touch; comes back behind it by itself.
- **`SideCamera`** and its system: looks at a plane from the side, with a dead zone, look-ahead and limits.
- **`CameraProbe`,** an interface through which a rig asks for free space, so `ember.camera` needs no physics.
- **`PhysicsCameraProbe`** in `kit-physics`, and one for planar collision in `ember.camera`.
- **Zones:** a level node or map object that changes a rig's values inside it.

## Non-goals
- First-person and strategy cameras (later phases), camera paths, cut scenes, split screen.
- Fading walls that stand between camera and character. The camera moves closer instead.
- Changing `TopDownCamera` and `OrbitCamera`.

## User-facing behaviour
- **Follow:** the player turns it with the right stick, the mouse or a drag on the right half of the touch screen. When
  the player does not turn it for `returnDelay` seconds and the character moves, it swings slowly behind it.
- **At a wall** it moves in at once, so that the wall never hides the character, and out again gently. Very close, the
  character is hidden instead of being shown from inside.
- **Side:** the hero may move inside the dead zone without moving the picture. The camera looks ahead in the running
  direction, and up or down only after a landing or a long fall, so that single jumps do not shake it.
- **A zone** changes `distance`, `pitch`, `fieldOfView`, `yaw` or the limits while the target is inside, with a smooth
  change of `blend` seconds.

## API sketch
```java
// Happy path
FollowCamera rig = world().add(cameraEntity, new FollowCamera());
rig.target = world().ref(hero);
world().addSystem(new FollowCameraSystem(world(), context.renderer().camera(), context.time(), context.input(),
        new PhysicsCameraProbe(physics)));          // the arguments of the other rigs, and the probe

@PublicApi public final class FollowCamera {
    public EntityRef target;
    public final Vector3 focusOffset = new Vector3(0, 1.4f, 0);
    public float distance = 5f, minDistance = 0.8f;
    public float yaw, pitch = 15f, minPitch = -30f, maxPitch = 70f;
    public float fieldOfView = 60f;
    public float smoothing = 12f;                    // of the focus, per second
    public String lookAxis = "look";                 // a 2D axis in input.json; null: the game turns it
    public float lookSpeed = 160f;                   // degrees a second at a full stick
    public float dragSpeed = 0.2f;                   // degrees a pixel of mouse or finger
    public float returnDelay = 1.5f, returnSpeed = 90f;   // 0 speed: never by itself
    public float probeRadius = 0.25f;
    public int probeMask = ~0;
    public float hideCloser = 0.9f;                  // metres; hides the target's model when closer
    public float actualDistance;                     // written by the system
    public boolean returning;                        // written: it swings behind the target by itself
}
@PublicApi public final class SideCamera {
    public EntityRef target;
    public final Vector3 axis = new Vector3(1, 0, 0);     // the running direction; the view is across it
    public float distance = 12f, height = 1.5f, pitch = 8f, fieldOfView = 40f;
    public final Vector2 deadZone = new Vector2(1.2f, 2f);
    public float lookAhead = 2.5f, lookAheadSeconds = 0.6f;
    public float smoothing = 6f, verticalSmoothing = 4f;
    public boolean waitForLanding = true;
    public boolean targetGrounded = true;                 // written by the game, or by CharacterControllerSystem
    /** Limits of the picture along axis and Y, in metres; null: none. */
    public Rectangle bounds;
}
// ember.input: what turns a camera besides a stick
public interface Input {
    /** Pixels of this frame from the caught mouse, or a finger that went down on the right half beside the controls. */
    Vector2 lookDelta(Vector2 out);
    /** Hides the mouse and keeps it in the window; no effect on Android. Let go while a menu is open. */
    void setMouseCaught(boolean caught);
}
/** Tells a rig how far it can move back from a point. */
@PublicApi public interface CameraProbe {
    /** Metres free from the point along the direction for a ball of this radius, at most {@code distance}. */
    float free(Vector3 from, Vector3 direction, float distance, float radius, int mask, int ignore);
}
/** On a level node or map object: its box (the entity's scale) changes the rig while the target is inside. */
@PublicApi public final class CameraZone {
    public float distance, pitch, yaw = Float.NaN, fieldOfView;   // 0 or NaN: unchanged
    public float blend = 0.8f;
    public int priority;
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** a rig with a target and one system; the probe may be null.
- **Names:** follow rig, dead zone, look-ahead as in F3-019 and other engines.
- **Units and conventions:** metres, degrees, seconds; yaw 0 looks along +Z, pitch above the horizon, as the other rigs.
- **Per-frame calls:** only inside the systems, without allocation; one or two probes a frame.
- **Cost:** zones are looked at one by one; a level has few.
- **Internal state:** as with the other rigs, `focus` may be read.
- **Misuse:** two enabled rigs give F3-019's warning; a missing `lookAxis` is named with the axes there are.

## How it works
- **`CameraPose`** (F3-019) places both, so shake and pixel snapping work unchanged.
- **The probe** sweeps a ball from the focus to the wanted place and ignores the target. It shortens the distance at
  once and lengthens it with easing. A second probe slightly beyond keeps the distance from jumping at door frames.
- **The focus starts free:** when the point beside the head is inside a wall, the probe begins at the capsule's axis.
- **Turning and walking:** `CharacterControls` (F3-064) reads the camera's direction, so "forward" stays away from the
  player. While the camera swings back by itself, the walking direction is kept for a held stick, or the hero would walk
  in circles.
- **Phase `LATE`,** at interpolated positions, as the other rigs.
- **The side camera's height** is taken over when the target lands, or when it leaves the dead zone by falling.

## Data model
Three components, registered by the core. Map files and levels can place a `CameraZone`; the editor draws it as a box.

## Dependencies
`ember.camera` uses `ember.render`, `ember.input` (new for this package; rule 2 allows it) and `ember.collision` for the
planar probe. `PhysicsCameraProbe` is in `kit-physics`.

## Lifecycle/resource ownership
Plain data. A target that dies leaves the camera where it is, as with the other rigs.

## Error handling
Values outside their range (`minDistance` above `distance`, pitch limits crossed, an `axis` of length 0) are logged once
with the entity's name and clamped, as F3-019 does.

## Performance considerations
At most 0.1 ms a frame on the phone with the probe. No garbage.

## Worked example
"Works" in `demo-physics` uses `FollowCamera` for its character; key V changes to `SideCamera` along the ferry.

## Acceptance criteria
1. The follow camera turns with stick, mouse and touch, keeps its pitch limits, and returns behind a running character.
2. In a room of 3 m, in a corridor and beside a pillar no wall comes between camera and focus, checked by a ray every
   frame of a scripted walk; the distance changes without jumps outwards.
3. The target's model is hidden closer than `hideCloser` and shown again.
4. The side camera keeps still inside the dead zone, looks ahead in both directions, and does not move up during a jump
   that lands at the same height.
5. `bounds` hold for the edges of the picture at any window shape.
6. Zones blend in and out, the higher priority wins, and leaving restores the rig's own values exactly.
7. On a platform at 4 m/s neither camera shakes: the character stays within 2 pixels at 1080p in a steady ride.
8. Holding forward while the follow camera returns gives a straight walk.
9. `TopDownCamera`, `OrbitCamera` and all demos are unchanged.
10. Works on desktop and phone. `gradlew build` passes.

## Tests
`FollowCameraTest`, `SideCameraTest`, `CameraZoneTest` with a fake probe in `ember-core` (1, 3 to 6, 8);
`CameraProbeTest` in `kit-physics` (2, 7). By hand: 1 with each input device, 10.

## Risks/open questions
1. **The camera moves closer rather than fading walls.** **Proposed: yes.** Fading needs changes in the materials and
   looks wrong with shadows; it can be added later.
2. **Returning by itself** is a matter of taste. It is on by default and a setting can switch it off in the demos.
3. **Touch:** the right half of the screen turns the camera, beside the jump button. The regions are to be tried on the
   phone.

## Notes for the implementer (2026-12-17)
Read "Handing over" under Phase 5 in `IMPLEMENTATION_PLAN.md` first.

**Settled here, as the sketch left it open**
- **Mouse and touch:** an axis in `input.json` cannot name the mouse's movement, and `Input.dragDelta` is the first
  finger's only, which is the thumb on the stick. Hence `lookDelta` and `setMouseCaught` above. The rig adds
  `lookDelta` to `lookAxis`. Other implementations of `Input` (test fakes) need the two methods as well.
- **Landing:** `ember.camera` cannot know the character. `SideCamera.targetGrounded` is written each step by
  `CharacterControllerSystem` for rigs that follow its character; a kit may use `ember.camera`. Without a character the
  field stays true and the camera follows every height through the dead zone.
- **Walking straight while the camera returns** (criterion 8): `CharacterControlsSystem` keeps the yaw it used when the
  stick was pushed for as long as `FollowCamera.returning` is true and the stick keeps its direction within 15 degrees.
- **Interpolation:** `LATE` systems see positions between two steps through `Time.alpha()`, as `TopDownCameraSystem`
  does.
- **The planar probe** is `PlanarCameraProbe` in `ember.camera`; the package may use `ember.collision`
  (`ARCHITECTURE.md`, rule 3). `ember.input` is allowed already, as `OrbitCameraSystem` uses it.

**To read:** `TopDownCameraSystem`, `OrbitCameraSystem`, `CameraPose` and `RigGuard` for how a rig is built;
`PhysicsCharacters` for the way from an entity to a cast that leaves the entity itself out.

**Tests:** `WorksWalkTest` shows how the demo's map is run without a window, which criterion 2 can use. Criterion 7 is
checked from the numbers of `CameraPose`, not from pictures.

## Implementation notes (2026-12-17)
Criteria 1 to 9 are met by tests: the rigs with real input events and a fake probe in `ember-core`; a walk through a
room, a corridor and beside a pillar, a ride at 4 m/s and the straight walk with a character and real bodies
(`CameraProbeTest`). Criterion 10: "Works" on the phone in release (stick, drag, "View") and on the desktop (keys). The
right stick of a pad and the caught mouse were tested with events only, not by hand. Screenshots: `F3-066-follow.png`,
`F3-066-side.png`.

**Measured** on the phone in release ("Measure" in "Works", a camera that turns around the character): 0.022, 0.017 and
0.015 ms a frame, budget 0.1 ms.

**How it differs from the sketch**
- `CameraZone` has `fixedYaw` beside `yaw`, and 0 leaves the pitch as it is. NaN as "unchanged" cannot be edited in the
  map editor nor written in Blender.
- `CameraZone.limits`: the side camera's picture stays inside the zone's box. The text under "Scope" promised limits, the
  sketch had no field for them.
- `FollowCamera.targetCarried` is the speed of what carries the target, written by the character kit. Without it a ride
  turned the camera.
- `focusOffset` of the follow camera is turned with the view, so a little X looks over a shoulder.
- `minDistance` limits what `distance` and zones may ask for. A wall still brings the camera closer, else criterion 2
  fails in a narrow room.
- `returning` stays true until the player turns the camera, not only during the swing. A held stick keeps its way for as
  long; otherwise it would turn round when the camera arrives.
- Both rigs have `enabled`, `pixelSnap` and `focus`, as the older rigs do. A target that moves more than 5 m in one frame
  was put there, and the camera goes along at once.
- The second, larger ball starts to bring the camera in before a wall is in the way, so door frames do not make it jump.
- The side camera keeps the target in the picture when it climbs or falls far without landing.

**Easing without shaking:** `CameraPose.follow` takes the target's speed into account. With plain easing the lag behind a
steady target changes with the length of each frame.

**Known limits**
- Loose bodies stop the camera like walls. Give them a layer and leave it out of `probeMask` where that disturbs.
- The planar probe looks at the height of the focus only.
- Turning a stick more than 15 degrees while the camera has swung changes the walking direction to the camera's, at once.

**Changed with I3-810 (2026-12-17):** `FollowCamera.invertPitch`; `Input.setMouseCaught` is ignored where there is no
mouse (Android), as its description always said.
