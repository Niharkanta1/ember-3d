# F3-178 — Fewer animation steps far away

- Status: Ended by its measurement 2026-12-29, nothing built; not reviewed by the developer yet (spec approved
  2026-12-28)
- Phase: 11, part A
- Module / package: `ember-core` (`ember.animation`, `ember.render`)
- Depends on: F3-026, F3-036, F3-067, F3-135 (what hangs on bones)
- Tasks: I3-1830

## Goal
Animated people far away or out of view cost the phone less. Today every model with a clip is posed in every frame,
also behind the camera. Guide chapter 02 names it as "likely the phone's main cost in a full wave", and F3-137 planned
it for villages; neither was measured or built.

## Scope
1. **Measure first:** the share of posing in a frame, on the phone, in `demo-arena`'s full wave and the village of
   `demo-rpg3d`. **If posing takes less than 1.5 ms in both, the task ends there** with the numbers.
2. **`AnimationDetail`:** by its size on the screen a model is posed in every frame, every 2nd or every 4th. In
   between it keeps its pose. Models take turns, so each frame costs about the same.
3. **Out of view** a model is not posed. Its clip's time goes on, and events and `finished` come when they should.
4. **Always in full:** a model with something on its bones that is in view (`BoneAttachment`), root motion, limbs that
   reach (`Limbs`), a `PoseOverride`, ragdolls, view models, and whoever has `Animator.fullDetail`.
5. **On by default at the quality levels LOW and MEDIUM,** off at HIGH; a game can set it.

## Non-goals
Simpler skeletons or models far away (`DetailLevels` has the second), baked animation for units (F3-143 has it),
posing on the graphics card.

## User-facing behaviour
Nothing visible at the distances of the demos' cameras. Far people move in small steps when one looks closely.

## API sketch
```java
AnimationDetail detail = renderer.animationDetail();
detail.enabled = true;
detail.halfBelow = 0.12f;       // smaller than this share of the picture's height: every 2nd frame
detail.quarterBelow = 0.05f;    // every 4th
animator.fullDetail = true;     // this one always
```

## API review
- **Happy path:** nothing to do. **Units:** shares of the picture's height, 0 to 1. **Per-frame calls:** none of the
  game's. **Internal state:** plain settings, read each frame. **Cost:** none.
- **Misuse:** `quarterBelow` above `halfBelow`: the smaller step wins; Javadoc.

## Data model
`Animator.fullDetail` is a new prefab field, false when missing. For each model its turn and the frame of its last
pose.

## Dependencies
None new.

## Lifecycle/resource ownership
As the animation players today.

## Error handling
None new. A model coming into view is posed in that same frame, never shown in an old pose.

## Performance considerations
Phone, a full wave of `demo-arena`: posing at most 60% of the time before. Nothing is allocated. With several views
the largest size counts.

## Worked example
A sniper scope: `detail` measures size on the screen, so zooming in brings full steps by itself.

## Acceptance criteria
1. The limit above, measured on the phone, or the numbers that ended the task.
2. Events come in the same step of the game with and without it (footsteps, hits), in view or not.
3. Pictures of models above `halfBelow` are the same, pixel for pixel.
4. Swords, hats and riders on bones do not jitter against their models.

## Tests
`AnimationDetailTest` (turns, coming into view, events, exceptions), an allocation test, pictures in `demo-viewer`.

## Risks and open questions
1. **Rules read bones** (hit boxes on bones, muzzles). Every reader must get a fresh pose; they are listed before the
   code is written, and those that ask are posed on demand.
2. **Question: on by default on phones?** *Proposed:* yes, at LOW and MEDIUM, since that is where it is needed.

## Implementation notes (2026-12-29)
**The task ended at scope 1:** posing typically takes less than 1.5 ms in both scenes. `AnimationDetail` was not built.

Measured on the phone (RMX3461) in release builds with a temporary stopwatch around `AnimationPlayer.animate`, which
moves the clocks and poses. Each value is one of the spans of 300 frames; the first span of the arena, still without
enemies, is left out.

| Scene | Models, in view | Median of a span | 95th percentile of a span | Worst frame |
|---|---|---|---|---|
| `demo-arena`, wave 18, 24 enemies at once | 25, 25 | 0.34 to 1.14 ms | 1.43 to 1.76 ms | 3.4 ms |
| `demo-rpg3d`, village, `--run walk` | 9, 4 to 9 | 0.18 to 0.46 ms | 0.43 to 0.90 ms | 2.2 ms |

- **The spec does not say which number counts.** The median was taken. In the arena about one frame in twenty is over
  1.5 ms.
- In the full wave the game ran 300 frames in 5.0 s, span after span: 60 frames a second.
- For the arena the player could not be hurt and the waves began at 18. The stopwatch and both changes are removed.
- **The goal's "also behind the camera" was out of date:** since F3-067 a model that is neither in view nor casting a
  shadow is not posed, and its clip goes on. Scope 3 therefore exists already.
- When it would be worth taking up again: a scene with 50 animated people or more in view on a phone.
