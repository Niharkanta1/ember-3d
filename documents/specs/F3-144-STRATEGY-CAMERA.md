# F3-144 — The camera of a strategy game

- Status: Ready; approved by the developer 2026-12-23 with the proposed defaults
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
