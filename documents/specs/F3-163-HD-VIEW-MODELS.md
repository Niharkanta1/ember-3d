# F3-163 — Weapons close to the eye

- Status: Ready for review; written 2026-12-23, not reviewed by the developer yet
- Phase: 10
- Module / package: `ember.camera`, `kit.combat`
- Depends on: F3-128 (view model), F3-129, F3-154, F3-161 (limb IK)
- Tasks: I3-1700

## Goal
The weapon fills a quarter of the screen for the whole game, so it has to look and move like a thing with weight.

## Scope
- **Drawn well:** the near layer gets light from all lamps, shadows from sun and lamps, its own shadow on itself, and
  reflections from the probe where the player stands.
- **Arms:** two arms with gloves whose hands follow grip and magazine by `LimbIk`.
- **Movement:** a spring for turning, walking, landing and leaning on walls; each weapon has its own file of numbers.
- **Handling clips:** draw, put away, reload (with a round left and without), look at it; events throw out cases and
  play sounds. Reloading can be broken off and goes on at the right step.
- **Sights:** iron sights, a red dot that stays on the target when the head moves, and a scope that shows an enlarged
  picture in its glass (a `RenderView`, drawn only while aiming).
- **Parts:** sight, barrel and magazine can be changed and change the numbers.
- **High frame rates:** movement looks the same at 60 and at 180 frames a second.
- **Editor:** the prefab editor shows a weapon at hip and at the eye, with handles for both; `guide/editor/prefabs.md`.

## Non-goals
A workbench for the player, two weapons at once, legs seen from above.

## API sketch
```java
// ViewModel, new
public float weight = 1f;                                // how slowly it follows
public String motion;                                    // asset with springs and curves
@PublicApi public final class WeaponSight {
    public enum Kind { IRON, DOT, SCOPE }
    public Kind kind;
    public float zoom = 1f, eyeDistance = 0.06f;
}
@PublicApi public final class WeaponParts {
    public void fit(String place, String part);
    public String at(String place);
}
```

## Performance
The near layer at most 0.8 ms GPU; the scope's second picture at most 2.5 ms, at half size with simpler shadows.

## Acceptance criteria
1. The shot goes through the dot or the scope's cross at 10, 50 and 200 m, wherever the weapon sways.
2. Walking through a wall's shadow darkens weapon and wall alike.
3. The same run at 60 and at 180 frames a second gives the same path of the weapon within 2%.
4. A reload broken off after the magazine is out goes on with the new magazine, and ammunition is right in every case.
5. `demo-fps` looks and plays as before on desktop and phone.

## Tests
`SightTest` (1), `ViewMotionTest` (3), `ReloadStepsTest` (4), picture tests (2), the runs of `demo-fps` (5).

## Risks and questions
- **Proposed default:** three weapons made by script in Blender with rounded edges and baked normals: rifle, pistol,
  marksman's rifle. Invented ones, not copies of real makes.
