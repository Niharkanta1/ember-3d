# F3-138 — Vehicles on ray-cast wheels

- Status: Implemented 2026-12-23. Written and implemented under the developer's standing approval
  ("proceed with the implementation without the approval. choose recommended defaults", 2026-12-23); not reviewed by
  them yet
- Phase: 8
- Module / package: `kit.vehicle` (data, controls), `kit.physics` (the wheels)
- Depends on: F3-060, F3-061 (bodies, rays), F3-105 (prefab children)
- Tasks: I3-1410

## Goal
A car is a prefab: a dynamic body with wheels as children. It drives, brakes, slides and lands believably, is tuned with
a few numbers in the editor, and is steered by a person, a script or a driver through the same component.

## Scope
- **`Vehicle`** (component): power, top speed, brakes, steering angle at rest and at top speed, downforce, how far it
  leans; written: speed, gear and revs for sound, wheels on the ground, sliding.
- **`Wheel`** (component of a child entity): radius, spring travel, stiffness, damping, grip, whether it steers, drives
  and has the hand brake; written: on the ground, load, slip, contact point and normal. Its `Transform` is where it
  hangs at rest; the system moves and turns it for the picture.
- **`VehicleControl`** (component): throttle, brake, steer, hand brake, each -1 or 0 to 1. The brake drives backwards
  once the car stands.
- **`VehicleControlsSystem`:** a person's input for the car with `PlayerDriver`; steering is eased for keys.
- **`VehicleSystem`** (`kit.physics`, before `PhysicsSystem`): one ray a wheel, spring and damper along the ground's
  normal, tyre forces within what grip and load allow, engine, drag, downforce.
- **`Surface`** (component of a ground body): `grip` and `drag`, so grass slows and ice slides.

## Non-goals
Gearboxes one shifts by hand, damage to the body, trailers, tracks and motorcycles, tyre wear, a simulation of real
cars.

## Decision: our own wheels, not Jolt's vehicle constraint
ADR3-005 left this to be checked. xJolt 5.3 has `WheeledVehicleController`, but it needs a listener and a tester of its
own kept alive in native memory, more xJolt types behind `ember-physics`, and tuning by engine curves and differentials.
Four rays and forces over the public `Physics` API give the arcade handling the roadmap asks for, and can be read and
changed. The constraint stays possible later behind the same components.

## API sketch
```java
@PublicApi public final class Vehicle { public float power = 9f, topSpeed = 45f, brakes = 14f, steer = 32f, ...; }
@PublicApi public final class Wheel { public float radius = 0.35f, travel = 0.25f; public boolean steers, drives; ... }
@PublicApi public final class VehicleControl { public float throttle, brake, steer; public boolean handBrake; }
@PublicApi public final class VehicleSystem extends EntitySystem {
    public VehicleSystem(World world, Physics physics);
}
```

## Performance
Six cars: 0.6 ms a step on the phone, 24 rays, no garbage per step.

## Acceptance criteria
1. Put down 0.5 m above the ground a car stands still within 2 s, level within 1 degree, and stays so for 10 s.
2. It reaches 90% of its top speed on a straight, and stops from there within 5 s.
3. At full steering at half its top speed it goes round without tipping over; the hand brake makes the back slide.
4. Over a jump of 1.5 m it lands on its wheels and drives on.
5. On a surface with half the grip the way to stop is at least 1.6 times as long.
6. No garbage per step.

## Tests
`VehicleTest` in `kit-physics` with real physics (1 to 6).

## Risks
How it feels is judged by playing; the numbers are data for that reason.

## Implementation notes (2026-12-23)
- **Wheels of our own,** not Jolt's vehicle constraint (ADR3-005 left that to this phase): one ray, one spring and one
  push a wheel. So grip, surfaces and the numbers in the editor are ours, and nothing of xJolt shows.
- **Cost:** six cars with their drivers, the race and the physics of a whole track take 0.045 ms a step on the desktop
  (`DriverTest`).
- **`RigidBody.linearDamping` must be 0** on a car, or it stays below `topSpeed`: the engine's push fades out towards
  it.
- **A prefab's child has its `position` beside `components`.** In a `Transform` it is overwritten: all wheels are then
  in the middle and the car jumps and does not turn. No message says so.
- Tests: `VehicleTest` (6).
