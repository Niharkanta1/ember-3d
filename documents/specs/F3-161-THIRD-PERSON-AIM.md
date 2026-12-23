# F3-161 — Aiming over the shoulder

- Status: Ready for review; written 2026-12-23, not reviewed by the developer yet
- Phase: 10
- Module / package: `ember.camera`, `ember.animation`, `kit.character`, `kit.combat`
- Depends on: F3-066 (follow camera), F3-067 (animation), F3-129 (weapons)
- Tasks: I3-1680

## Goal
The player runs freely, aims over the shoulder, and hits exactly what the cross points at.

## Scope
- **`ShoulderCamera`:** beside the character, left or right, nearer and narrower when aiming; walls push it in without a
  jump, and the character fades when it is too close.
- **From the cross to the barrel:** the camera's ray finds the point aimed at, and the shot goes there from the muzzle.
  If something stands between muzzle and point, the cross shows that the shot will hit it.
- **The body follows the aim:** the upper body turns up to 70 degrees and bends up and down (`PoseOverride`), then the
  feet step round. Legs keep running where they go: forward, sideways, backwards.
- **`LimbIk`** (engine): two-bone reach for arms and legs, after the clips. The second hand stays on the weapon, and
  feet stand on slopes and stairs.
- **Aim help** for pads: slower turning over a target, and none with a mouse.
- Reload, change of weapon and hits as animation layers over the legs; recoil moves camera and arms.

## Non-goals
Whole-body IK, motion matching, melee.

## API sketch
```java
@PublicApi public final class ShoulderCamera {
    public EntityRef target;
    public final Vector3 free = new Vector3(0.5f, 1.6f, 3.2f), aiming = new Vector3(0.6f, 1.55f, 1.5f);
    public float aim;                                    // 0 to 1
    public int side = 1;                                 // 1 right, -1 left
    public boolean point(Vector3 out);                   // what the cross points at
}
@PublicApi public final class LimbIk {                   // component; several per entity
    public String upper, lower, end;                     // bones
    public final Vector3 target = new Vector3(), bend = new Vector3();
    public float weight;
}
@PublicApi public final class AimBody { public float yaw, pitch, mostTurn = 70f; }   // kit.character
```

## Performance
20 characters with four limbs each: 0.2 ms a frame on the desktop, no garbage. It also runs on the phone.

## Acceptance criteria
1. Standing, running and on a slope, 100 of 100 shots at still targets from 3 to 50 m hit the point under the cross.
2. With a pillar before the muzzle but not before the camera, the cross says so and the shot hits the pillar.
3. The hand stays within 1 cm of the grip through aiming, recoil and turning.
4. The camera never shows the inside of a wall or of the character along a run round corners.
5. Feet on stairs are within 2 cm of the step, and do not slide while standing.

## Tests
`ShoulderAimTest` (1, 2), `LimbIkTest` (3, limits, straight arm), `ShoulderCameraTest` (4), `FootIkTest` (5).

## Risks and questions
- The dummy has clips for aiming, shooting and reloading with one and two hands, for running sideways and for walking
  backwards, but not for running backwards. **Proposed default:** the walk backwards is played faster and the character
  is slower that way; the clips give the pose, and IK corrects the hands.
