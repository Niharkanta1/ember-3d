# S3-09 — Ragdolls with xJolt

- Time box: 1 day
- Phase: start of Phase 5b (with S3-10 it decides the Phase 5b task list)
- Related spec/ADR: `../specs/GD3-002-PHYSICS-SHOOTER.md` (ragdoll enemies, risk 1), ADR3-005 (no xJolt type leaves
  `ember-physics`), F3-060 to F3-064 (the physics module), F3-067 (the pose blender)
- Status: planned 2026-12-18, under the developer's approval of GD3-002's steps (2026-12-18)

## Question
Can xJolt's ragdolls drive our skinned glTF models, from the pose the animation left, and what do 6 of them cost on
the phone beside 150 moving bodies? Yes or no, with numbers.

## Approach
A throwaway module, `demos/spike-s3-09` (`core`, `desktop`, `android`), on `ember-core` and xJolt directly; no change
to the engine's modules. No download: xJolt 5.3.0.2 has `Ragdoll`, `RagdollSettings`, `Skeleton` and
`SwingTwistConstraint`.
- **The model:** the KayKit dummy of the platformers (`hero.glb`), skinned, running its run clip through the pose
  blender.
- **The ragdoll:** about 11 parts (hips, spine, chest, head, upper and lower arms, upper and lower legs) as capsules
  sized from the bone lengths, joined by swing-twist joints with limits. The other bones follow their parent part.
- **Handing over:** at a key press, or a timer in the measured run, a running dummy becomes a ragdoll in the pose of
  that frame, with the velocity of its last movement and the push of a hit.
- **Driving the model:** after each step the parts' poses are written to the model's bones, and the skin is drawn as
  now. Wrong axes or offsets show as a stretched or twisted skin.
- **Load:** 6 ragdolls at once beside 150 boxes, balls and barrels on a slope, as GD3-002's limits say, for 20 s.
- **Memory:** ragdolls made and removed 500 times; the process's native memory compared.

**Where:** desktop and the phone, release build, without worker threads (S3-02).

**Success**
- The skin follows the parts without stretching, from the animated pose, and the hand-over does not jump.
- Parts stay within their limits and do not pass through the ground or each other in a heap.
- 6 ragdolls and 150 bodies take at most 3 ms a step on the phone, the ragdolls at most 1 ms of it.
- Native memory does not grow over 500 ragdolls.

## Out of scope
- The API in `ember-physics`: a spec after the finding.
- Blending from ragdoll back to animation (getting up), powered ragdolls, ragdolls the player can stand on.
- Other models than the dummy; Ember Shooter's enemies are the same KayKit rig.

## Finding
Not run yet.

## Consequences
Written with the finding. Spike code is not merged.
