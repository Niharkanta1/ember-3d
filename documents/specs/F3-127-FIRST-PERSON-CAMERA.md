# F3-127 — First-person camera, look and crouching

- Status: Implemented 2026-12-23. Written for Phase 7b under the developer's standing approval ("proceed with
  implementation dont wait for approval. take best default for any approvals", 2026-12-23); not reviewed by them yet
- Phase: 7b
- Module / package: `ember.camera` (the rig), `kit.character` (crouching), `kit-physics` (the capsule's height)
- Depends on: F3-064 (characters), F3-065 (abilities), F3-066 (rigs, zones), F3-019 (shake)
- Tasks: I3-1300

## Goal
See through a character's eyes: turn with the mouse, a stick or a finger, walk where one looks, climb stairs without
the picture jumping, and crouch.

## Scope
- **`FirstPersonCamera`** (component on a camera entity) and **`FirstPersonCameraSystem`** (as the other rigs, in the
  same phase): the eye is `eyeHeight` above the target's feet; yaw and pitch from `lookAxis`, the caught mouse or a
  finger on the right half of the screen; the pitch is limited; the target faces the yaw (its `CharacterController`
  is steered by `CharacterControls`, which already goes by the camera).
- **Steps:** when the target's height changes by a step (up to `stepHeight`) while it stands on ground, the eye eases
  after it. Jumps, falls and platforms are followed at once.
- **Kick:** `kick(pitch, yaw)` turns the view, and part of it comes back by itself (recoil, F3-129).
- **Zoom:** `zoom` from 0 to 1 goes from `fieldOfView` to `zoomFieldOfView` and slows the look with it (aiming).
- **Aim:** `FirstPersonCamera.aim(...)`: from the eye along the view, for shots.
- **`Crouch`** (ability in `kit.character`): held or toggled by an action or `Intent.crouch`; the capsule becomes
  `height` high, its speed `speedShare`; standing up waits until there is room. The camera's eye follows, eased.
- The target's own models are hidden for this camera (they still cast shadows): `hideTarget`.

## Non-goals
Leaning, prone, climbing ladders by hand, head bob of the camera (the weapon bobs, F3-128), swimming.

## API sketch
```java
@PublicApi public final class FirstPersonCamera {
    public EntityRef target;
    public float eyeHeight = 1.6f, yaw, pitch, minPitch = -85f, maxPitch = 85f;   // pitch up is positive
    public float fieldOfView = 70f, zoomFieldOfView = 45f, zoom;
    public String lookAxis = "look"; public float lookSpeed = 200f, dragSpeed = 0.12f; public boolean invertPitch;
    public float stepSmoothing = 12f, kickReturn = 8f, kickReturnShare = 0.7f;
    public boolean faceTarget = true, hideTarget = true, enabled = true;
    public void kick(float pitch, float yaw);                     // degrees
    public void aim(Vector3 eye, Vector3 direction);              // of the last frame
}
@PublicApi public final class FirstPersonCameraSystem extends EntitySystem {
    public FirstPersonCameraSystem(World world, Renderer renderer, Input input, Time time, CameraShake shake);
}
// kit.character
@PublicApi public final class Crouch {
    public float height = 1.1f, speedShare = 0.5f, seconds = 0.15f;
    public String action = "crouch"; public boolean toggle;
    public boolean crouched;                                      // written
    public float lowered;                                         // written, metres that the eye is lower
}
```

## API review
- **Happy path:** one camera entity with a target; two lines. **Units:** degrees, metres, seconds; pitch up positive.
- **Per-frame calls:** the system; nothing allocated. **Misuse:** two rigs enabled: `RigGuard` warns, as before.
- **Pitch sign** differs from `FollowCamera` (its pitch is the camera's height above the horizon): the Javadoc says so.

## Errors
A dead target leaves the camera where it is. A missing action or axis warns once and is left out.

## Performance
Below 0.05 ms a frame on desktop; no garbage (allocation test).

## Acceptance criteria
1. Looking at yaw 90 and walking forward goes to +X; pitch stops at its limits; the finger turns only from the
   right half.
2. Up a stair of 0.25 m steps, the eye's height never changes by more than 0.06 m a frame at 60 fps; a jump is not
   eased.
3. A kick of 2° comes back by its share and never fights the player's own turn.
4. Crouched, a character of 1.7 m passes a gap of 1.2 m and does not stand up under it.
5. The target's models are not in the picture but are in the shadow.

## Tests
`FirstPersonCameraTest` (1, 2, 3, 5's flag), `CrouchTest` in kit-physics (4), allocation test.

## Risks
Motion sickness: no bob or roll by default. The developer judges the feel by hand.

## Implementation notes (I3-1300, 2026-12-23)
- `FirstPersonCameraSystem` has a second constructor with a `RenderView`: only with it are the target's models left out.
  They go into the layer `hiddenLayer` (31), which the view's mask leaves out, so shadows and other views keep them.
  This is `hiddenLayer` in place of the sketch's `hideTarget`: `Model.visible = false` would also take the shadow.
- Steps are told from slopes by their steepness (more than 1.2 m up for a metre of way), and only while the target
  stands on ground. The eyes follow on a spring that does not swing past: with a plain blend the first frame after a
  step was 7 cm, above the 6 cm of criterion 2.
- Looking gets slower with `zoom` by the ratio of the pictures' heights. Pulling against a kick uses it up.
- `Crouch` is changed by `CharacterControllerSystem` through the new `CharacterBackend.resize`, which
  `PhysicsCharacters` does with the new `Physics.setCapsuleHeight`: the feet stay, a taller capsule needs room. Backends
  without it (the default) log once that they cannot crouch.
- `Intent.crouch` for AI; with `CharacterControls` the action `crouch` may be missing in `input.json`.
- The editor's picture of a camera also shows `FirstPersonCamera` (guide page `views.md`).

**Deviations:** `hiddenLayer` as said. `lowered`, `targetGrounded` and `targetCarried` are public on the rig, as on
`FollowCamera`, so that a game without the character kit can write them.

**Checked:** `FirstPersonCameraTest`, `CrouchTest`, `CharacterControlsTest`, `CameraAllocationTest` (no garbage).
**Not checked here:** criterion 5 in a real picture, and the feel by hand; both with `demo-fps` (F3-131).
