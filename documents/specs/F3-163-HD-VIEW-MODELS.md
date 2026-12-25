# F3-163 — Weapons close to the eye

- Status: Implemented 2026-12-25 (approved 2026-12-23); how it feels is not reviewed by the developer yet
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

## Implementation notes (I3-1700, 2026-12-25)
**Made.** `ember.camera`: `ViewModel` with `weight`, `swayTurn`, `swayRoll`, `dip`, `length` (held back from walls) and
exact springs; `ViewSight` and `ViewSightSystem`; `ViewModelSystem.aim` says where a shot goes. Shaders `ember.sight` and
`ember.scope`. `kit.combat`: `ReloadSteps` with the event `ReloadStep`, `WeaponPart`, `WeaponParts`. The module
`demos/fps-common/core` (assets and `WeaponInHands`) with the scripts `make_weapons.py`, `make_sounds.py`, `shapes.py`;
two new surfaces, `satin` and `polymer`. Prefab editor: *Look from the hip*, *Look through the sight*, dots for hip,
sight, post, eye distance and muzzle.

**Deviations**
1. `ViewSight`, not `WeaponSight`: no engine class may be named after a kind of game (ArchitectureTest).
2. No `motion` asset. The numbers are in the weapon's prefab, where the prefab editor shows and changes them.
3. One model per weapon and sight (rifle with post, dot or scope; pistol; marksman's rifle with scope) instead of sights
   put on at run time. `WeaponParts` changes the numbers; the game picks the model.
4. Rounded edges with weighted normals instead of baked ones; the edges have a brighter metal of their own.
5. The clip of a step is stretched to the step's seconds. *Put away* is the lowering of the `ViewModel`, without a clip.

**Found on the way.** A shader that reads a picture of its own by the model's coordinates did not compile on a model
without textures; `ember.scope` was the first such one. The renderer now asks for the coordinates then.

**Checked** (`gradlew :demos:demo-fps-hd:desktop:runWeaponChecks`, `SightTest`, `ViewMotionTest`, `ReloadStepsTest`,
`HeldShapesTest`; all passed)
| Criterion | Result |
|---|---|
| 1 | `SightTest`: through dot, cross and post within half a pixel at 10, 50 and 200 m while it sways |
| 2 | Window check: in the wall's shadow the sleeve goes from 95 to 69, the ground from 63 to 37 of 255; a lamp lights it |
| 3 | `ViewMotionTest`: 1.5% and 1.3% apart between 60 and 180 frames a second |
| 4 | `ReloadStepsTest` |
| 5 | `demo-fps`'s tests pass unchanged; the phone was not measured |

RTX 4070, 2560 x 1440: the weapon 0.12 ms (budget 0.8), the scope's picture 0.5 ms more (budget 2.5), in a simple yard;
the demos measure both in a level.
