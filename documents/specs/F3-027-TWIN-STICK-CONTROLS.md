# F3-027 — Twin-stick controls

- Status: Implemented (I3-330, 2026-12-06; approved under the developer's standing approval of 2026-12-04, open
  questions taken as proposed)
- Phase: 2
- Module / package: `ember-core`, `dev.ember3d.input` (a new public helper, `TwinStick`); spike S3-07 as the worked
  example
- Depends on: F3-002 (pointer rays), F3-019 (the top-down camera's yaw and `aim`); Ember2D F-005 (gamepads), F-022
  and I-320 (touch joystick and aim stick), carried over
- Tasks: I3-330

## Goal
The first game (GD3-001) is a twin-stick shooter played with keyboard and mouse, a gamepad or two touch sticks. The
input layer already has every device: axes for WASD, pad sticks and the touch joystick, an on-screen aim stick that
holds a fire action, and pointer rays onto the ground. What is missing is the one piece of logic every twin-stick game
writes: turning those into a **world-space move direction**, a **world-space aim direction** that comes from
whichever aiming device was used last, and a **fire** flag, under a rotated camera. `TwinStick` does this, with the
aim snapping GD3-001 asks for on gamepad and touch.

## Scope
- **`TwinStick`** (`ember.input`, `@PublicApi`): a plain object (not a component) the game creates with its `Input`
  and the names of a 2D move axis, a 2D aim axis and a fire action, and updates once per frame in `UPDATE` (pointer
  queries are frame-only) with the player's position. Gameplay at the fixed step reads its results.
- **Move:** `axis2(move)` (WASD, left pad stick, touch joystick; analog values keep their length) turned into the
  ground plane (x, z) by the view yaw: stick up is away from the camera, stick right is screen right. `viewYaw` is the
  camera's yaw in degrees (`TopDownCamera.yaw`; 0 looks along +Z, so screen right is -X).
- **Aim, from the last aiming device:**
  - **Stick** (the right pad stick, the touch aim stick, or keys bound to the aim axis): while `axis2(aim)` is not
    zero, the aim is that direction turned by the view yaw, and the source becomes `STICK`.
  - **Mouse:** when the pointer moves on screen (more than half a pixel since the last update) while no stick aims and
    the on-screen controls are hidden, the source becomes `MOUSE`. While the source is `MOUSE`, the aim points from
    the player to where the pointer's ray meets the plane `y = planeY`, every frame (so it follows a moving player and
    camera). A point closer than `minMouseDistance` (0.25 m) to the player, or a ray that misses the plane, keeps the
    last aim.
  - **No aim input:** the aim keeps its last direction. With `aimFollowsMove` (default true) and a source other than
    `MOUSE`, it turns to the move direction while moving: the player faces where it walks when not aiming.
  - Before any input the source is `NONE` and the aim is the view's forward.
- **State to read:** `move(out)`, `aim(out)` (unit, x and z), `aimPoint(out)` (the mouse's ground point, or the player
  plus `aim × stickReach` for other sources; for a reticle), `aiming()` (a stick is pushed, or the source is
  `MOUSE`), `firing()` (`pressed(fire)`: the left mouse button, RT, or the aim stick past its fire threshold, as the
  bindings say), `aimSource()`.
- **Aim snapping:** `snapAim(targets, count, coneDegrees, maxDistance, strength)` takes target positions (x, z pairs)
  and pulls the aim towards the nearest target within `maxDistance` of the player and within half the cone of the
  aim: `strength` 0 does nothing, 1 aims straight at it. It applies only while a stick aims (never the mouse, which is
  already exact) and returns the index of the target, or -1. Gameplay calls it after `update`, with its enemy list.
- **Bindings stay data:** devices and buttons come from the game's `input.json` as before; the spec's worked example
  is the GD3-001 table:

  | Action | Keyboard and mouse | Gamepad | Touch |
  |---|---|---|---|
  | Move (axis) | WASD | left stick | floating joystick |
  | Aim (axis) | mouse on the ground | right stick | aim stick |
  | Fire (action) | left button | RT (`PAD_R2`) | aim stick past half |

  Dodge, interact and pause are ordinary actions (`kit.character` and the game, I3-340 and later).
- **Spike S3-07** becomes playable: the player walks with the move stick and fires its spray where it aims; with no
  input for a moment it walks its loop as before (so measurements stay comparable).

## Non-goals
- A component and system for the player (`kit.character`, I3-340): this task gives it its input.
- Aim assist beyond snapping (bullet magnetism, slow-down near targets), auto-fire, lock-on.
- Mouse aiming on a plane other than horizontal, or aiming at 3D points (heights): the game passes the plane height.
- Picking which gamepad: Ember has one gamepad (F-005).
- Changes to the input bindings format or to the on-screen controls.

## User-facing behaviour
On desktop the player moves with WASD and aims at the mouse; picking up a pad and pushing the right stick switches
aim to the pad until the mouse moves again. On a phone the left thumb moves and the right thumb aims and fires.

## API sketch
```java
package dev.ember3d.input;

@PublicApi public final class TwinStick {
    public enum AimSource { NONE, MOUSE, STICK }

    /** The camera's yaw in degrees (TopDownCamera.yaw); turns stick input into world directions. */
    public float viewYaw;
    /** Without aim input, turn the aim to the move direction (not with the mouse). Default true. */
    public boolean aimFollowsMove = true;
    /** Mouse points closer than this to the player (metres) keep the last aim. Default 0.25. */
    public float minMouseDistance = 0.25f;
    /** How far ahead of the player aimPoint lies for stick aiming (metres). Default 4. */
    public float stickReach = 4f;

    /** @throws IllegalArgumentException if a name is not bound (checked on the first update, by Input) */
    public TwinStick(Input input, String moveAxis, String aimAxis, String fireAction);

    /** Reads input for this frame; call once per frame in UPDATE with the player's position. */
    public void update(float playerX, float planeY, float playerZ);

    public Vector2 move(Vector2 out);      // x, z; length 0..1
    public Vector2 aim(Vector2 out);       // x, z; length 1
    public Vector3 aimPoint(Vector3 out);
    public boolean aiming();
    public boolean firing();
    public AimSource aimSource();

    /** Pulls a stick aim towards the nearest target in the cone; returns its index or -1. */
    public int snapAim(float[] targetsXZ, int count, float coneDegrees, float maxDistance, float strength);
}
```

```java
// in a game's UPDATE system
stick.viewYaw = rig.yaw;
stick.update(player.position.x, 0f, player.position.z);
stick.snapAim(enemyXZ, enemies, 30f, 12f, 0.5f);
stick.aim(dir); rig.aim.set(dir.x, 0f, dir.y);   // the camera leans where the player aims
// at the fixed step
stick.move(dir); player.velocity.set(dir.x * speed, 0f, dir.y * speed);
if (stick.firing()) { stick.aim(dir); weapon.fire(dir); }
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** one constructor with three names from `input.json`, one `update` per frame, then read `move`,
  `aim`, `firing`.
- **Names:** move, aim, fire: GD3-001's words; "twin-stick" is the genre's name for the control scheme, kept in the
  class name because it describes input, not a genre's rules (the architecture test's genre-word list does not
  include it).
- **Units and conventions:** metres, degrees; directions are (x, z) in a `Vector2`, as `FlowField.direction`.
- **Per-frame calls:** `update`, the getters and `snapAim` allocate nothing (an allocation test checks it).
- **Cost:** one plane intersection per frame with the mouse; `snapAim` is linear in the targets.
- **Internal state:** the last pointer position and last aim; nothing internal is exposed.
- **Misuse:** unknown names throw from `Input` on the first `update` (the input's own messages); calling the getters
  before `update` returns the `NONE` state; `snapAim` with `count` over the array's pairs throws
  `IllegalArgumentException`.

## Data model
None new. The axes and action are the game's bindings.

## Dependencies
- `ember.input` (its own `Input`), `ember.core` (`PublicApi`) and libGDX math. No camera types: the yaw is a float,
  so rule 2 of `ARCHITECTURE.md` holds.
- No new libraries.

## Lifecycle/resource ownership
A plain object owned by the game; nothing to dispose.

## Error handling
See "Misuse". `pointerOnPlane` throws when no camera is set; `update` only calls it while the source is `MOUSE`, and
the engine sets the camera before the first frame.

## Performance considerations
Negligible: a few vector operations per frame.

## Worked example
Spike S3-07: the player is driven by a `TwinStick` over `move`, `aim` and `fire` bindings (WASD, mouse, both pad
sticks and RT, the floating joystick and the aim stick on phones). It fires its spray along the aim and the top-down
camera leans along the aim (`TopDownCamera.aim` is a direction). After three seconds without input it walks its
loop again.

## Acceptance criteria
1. Move follows the axis turned by the view yaw: at yaw 0 stick up is +Z and stick right is -X; at yaw 90 stick up is
   +X. Analog lengths are kept.
2. A stick aim sets the aim direction (turned by the yaw) and the source `STICK`; releasing it keeps the aim.
3. Moving the mouse sets the source `MOUSE`; the aim then points from the player to the pointer's ground point, also
   when only the player moves. A point under `minMouseDistance` keeps the aim.
4. A stick aim takes over from the mouse; the mouse takes over again only when it moves. With touch controls shown,
   the pointer never switches the source.
5. `aimFollowsMove` turns the aim to the move direction without aim input (not with the mouse source).
6. `firing()` follows the fire action (mouse button, pad trigger, aim stick past its threshold).
7. `snapAim` pulls towards the nearest target in the cone and range by `strength`, ignores targets outside, does
   nothing for the mouse source, and returns the index or -1.
8. `aimPoint` is the mouse's ground point or the player plus `aim × stickReach`.
9. `update` and the getters do not allocate after warm-up.
10. Spike S3-07 is playable on desktop (mouse and keyboard) and the phone (two sticks).

## Tests
- `TwinStickTest` (headless, `DefaultInput` with its `GdxInputSource`, a fake pad, and `CameraPointerRays` over a
  top-down camera): criteria 1-8.
- `TwinStickAllocationTest`: criterion 9.
- Spike runs on desktop and the phone: criterion 10 (screenshots in the notes).

## Risks/open questions
1. Proposed: the mouse wins only when it moves, and a pushed stick always wins. A player resting a hand on a moving
   mouse while using a pad will see aim flicker; this is how most twin-stick games behave. Taken as proposed.
2. Proposed: `TwinStick` is a plain helper in `ember.input` rather than a component and system, so `kit.character`
   (I3-340) and games decide where the aim goes. Taken as proposed.
3. Risk: a phone game that hides the on-screen controls gets the mouse source from taps. Such a game should not use
   a `TwinStick` for aiming.

## Implementation notes (2026-12-06, I3-330)
- **Code:** `ember.input.TwinStick` (no other engine change). Spike S3-07: `input.json` binds `move`, `aim` and
  `fire` (WASD, arrows, both pad sticks, RT, the left mouse button, the floating joystick and the aim stick); `look`
  moved from a tap to an on-screen "M" button (and `M`, `PAD_Y`), since taps now aim and fire.
- **Tests:** `TwinStickTest` (9) covers criteria 1-8 through `DefaultInput`, a fake pad and a top-down camera;
  `TwinStickAllocationTest` (1) covers criterion 9. It measures only the twin-stick calls, after a first measured
  pass: the very first pass showed 192 bytes once over 1 000 frames (the measuring warming up), none after.
- **Spike runs (criterion 10):**

  | Where | Input | Frame | Engine (overlay) | Render calls |
  |---|---|---|---|---|
  | Desktop, RTX 4070, vsync 180 Hz | WASD and the mouse, held by a script | 5.55 ms (180 fps) | 0.99-1.05 ms | 166 |
  | Developer's phone (RMX3461) | the joystick and the aim stick, one at a time (`adb shell input swipe`) | 16.7 ms (60 fps) | 15.1 ms | 166 |

  Screenshots: `F3-027-desktop.png` (moving and firing at the mouse), `F3-027-phone.png` (the aim stick pushed up
  and left, past the fire threshold). The player moves with the keys and the joystick, faces and fires where it aims,
  and the camera leans along the aim.
- **Not checked:** a real gamepad (the pad path is covered by the fake pad in `TwinStickTest`), both thumbs on the
  phone at once (adb drives one pointer; the on-screen controls are multi-touch since Ember2D F-022), and the API 23
  emulator.
- **Deviations:** the spec first named `aimPoint` for `TopDownCamera.aim`; that field is a direction, so the camera
  takes `aim` instead (the spec is corrected). `snapAim` also turns `aimPoint`.
