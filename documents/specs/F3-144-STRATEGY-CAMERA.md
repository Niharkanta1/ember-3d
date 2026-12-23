# F3-144 — The camera of a strategy game

- Status: Implemented 2026-12-23
- Phase: 9
- Module / package: `ember.camera`, `ember.input`
- Depends on: F3-019 (top-down camera), F3-020 (picking)
- Tasks: I3-1510

## Goal
A camera that moves freely over the map: by keys, screen edge, mouse and two fingers, without covering what is played.

## Scope
- **`StrategyCamera`** (component) and **`StrategyCameraSystem`:** a point on the ground, zoom from 0 (near) to 1 (far),
  turn. Distance and pitch follow from the zoom by two pairs of numbers: flat when near, steep when far.
- **Moving:** by a vector (keys, stick), by the screen's edge, by dragging the ground, which stays under the pointer.
  Speed grows with the distance. Everything is eased; `jumpTo` is not, `glideTo` is.
- **Zoom** goes towards the pointer. Turning by keys or two fingers; it can be switched off.
- **Bounds,** a rectangle; the point keeps to the ground's height by a question the game gives (terrain, map or plane).
- **`Gestures`** (`ember.input`): tap, double tap, long press, drag, pinch and turn, as values a game reads each frame,
  with the finger that began on a button left out. Today each widget has its own.

## Non-goals
Following a unit from close by (`FollowCamera` does it), split screen, a free flying camera.

## API sketch
```java
@PublicApi public final class StrategyCamera {
    public final Vector3 focus = new Vector3();
    public float zoom = 0.5f, yaw;
    public float nearDistance = 10f, farDistance = 45f, nearPitch = 40f, farPitch = 65f;
    public Rectangle bounds;
    public final Vector2 move = new Vector2();       // -1 to 1, written each frame by the game or the controls
    public void jumpTo(float x, float z);
    public void glideTo(float x, float z, float seconds);
}
@PublicApi public final class Gestures {
    public boolean tapped(Vector2 out);
    public boolean held(Vector2 out);
    public boolean dragging(Vector2 from, Vector2 now);
    public float pinch();                            // 1: no change since the last frame
    public float turn();                             // degrees since the last frame
}
```

## Performance
0.05 ms a frame on the phone, no garbage. The camera runs on unscaled time: it moves while the game is paused.

## Acceptance criteria
1. While the ground is dragged, the point under the pointer stays there within 2 pixels at every zoom.
2. Zooming keeps the point under the pointer in place in the same way.
3. The camera never leaves its bounds and never goes under a hill.
4. A tap, a drag, a pinch and a long press are told apart; a finger on a button is none of them.
5. It moves at the same speed at time scale 0, 1 and 3.

## Tests
`StrategyCameraTest` (1, 2, 3, 5), `GesturesTest` (4).

## Risks and questions
**Proposed default:** the screen's edge moves the camera on the desktop, and can be switched off in the settings.

## Implementation notes (2026-12-23)
All criteria are done in `StrategyCameraTest` and `GesturesTest`, on a plane and on hills 8 m high; no garbage per
frame. Time on the phone and the feel in the hand are judged in `demo-strategy` (F3-151).

- **The point under the pointer** is kept by working the focus out from it each frame, so nothing drifts.
- **Zoom** grows by equal shares of the distance, so each step of the wheel looks alike.
- **Over a hill** the whole camera is lifted; the pitch stays.
- **`CameraGround`** is the question about the height; without one the ground is a plane.
- **Added:** `turn`, `fingerDrag`, `dragAction` and `screenEdge` in the component; `doubleTapped`, `dropped`, `dragHeld`
  and `twoFingers` in `Gestures`. `Gestures.update` is called by the game once a frame.
- **The edge** counts only once the mouse has moved, so a game that starts with the mouse there stays still.
- The editor shows the camera's picture as for the other rigs.
