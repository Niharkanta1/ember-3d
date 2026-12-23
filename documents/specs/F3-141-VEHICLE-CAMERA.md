# F3-141 — The camera of a car

- Status: Implemented 2026-12-23. Written and implemented under the developer's standing approval
  ("proceed with the implementation without the approval. choose recommended defaults", 2026-12-23); not reviewed by
  them yet
- Phase: 8
- Module / package: `kit.vehicle`
- Depends on: F3-066 (`CameraProbe`), F3-024 (`CameraShake`)
- Tasks: I3-1440

## Goal
One looks at the car from behind or out of it, and speed is felt.

## Scope
- **`VehicleCamera`** (component of a camera entity): target, view `CHASE`, `COCKPIT` or `BONNET`, offsets for each,
  field of view at rest and at top speed, looking back.
- **`VehicleCameraSystem`:** chase: follows the way the car goes rather than where its nose points, so a slide is seen;
  stays level when the car rolls over; walls bring it nearer. Cockpit and bonnet are fixed to the car, with part of its
  tilt taken out.
- A change of view and `putBack` are cuts, not flights.

## Non-goals
Replays, cameras beside the track, split screen (views exist: ADR3-013), mirrors.

## Acceptance criteria
1. In a slide of 30 degrees the chase camera looks along the way within 10 degrees.
2. The picture does not jerk: for a steady drive the car stays at one place on the screen within 2 pixels at any frame
   rate.
3. No wall is between camera and car.
4. After `putBack` the next picture is behind the car.

## Tests
`VehicleCameraTest` in `kit-gameplay` (1, 2, 4), with a probe (3).

## Implementation notes (2026-12-23)
- As specified; the shake is `VehicleCamera.shake`, since that of `kit.common` belongs to its own cameras.
- Tests: `VehicleCameraTest` (5). Seen in `demo-racing` from behind and from the cockpit; the look back and the view
  from the bonnet are only tested.
