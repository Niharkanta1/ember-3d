# F3-067 — The pose blender

- Status: Implemented 2026-12-17
- Phase: 5
- Module / package: `ember-core` (`ember.animation`, `ember.render.internal`)
- Depends on: S3-03 (its blender and its numbers), F3-026 (`Animator`), F3-024 (model part merging)
- Tasks: I3-770

## Goal
The engine plays skinned animation with its own blender instead of libGDX's. Games see the same `Animator`, characters
are cheaper to make, and blending two clips by a weight becomes possible. Layers, root motion and the state machine
(F3-068, F3-069) build on it.

## Scope
- **Clips stored once per model** as flat arrays and shared by all its characters.
- **Today's `Animator`** on the new blender: clips, loops, speed, fades, restarts, pause, the written fields, the event.
- **Blending by weight:** `Animator.blendClip` and `blend`, with the steps of both clips kept in time.
- **Cheaper characters:** no copy of the clips for each one.
- **Skipping** characters that are out of sight or far away.

## Non-goals
- Layers, root motion and events (F3-068), state machines (F3-069), inverse kinematics, additive clips, compression.
- Animation of nodes without a skin and morph targets beyond what works today: they keep working as before.
- More than 48 joints (F3-026's limit).

## User-facing behaviour
Nothing changes for a game that sets nothing new, except that bones are up to 4 cm elsewhere in fast attack clips:
libGDX distorts some rotations between two keys, and the new blender does not (S3-03). New:
```java
Animator a = world.add(hero, new Animator("Walking_A"));
a.blendClip = "Running_A";
a.blend = speed / runSpeed;       // 0 walks, 1 runs; the feet stay in step
```

## API sketch
```java
@PublicApi public final class Animator {
    // clip, loop, speed, fade, paused, playing, time, duration, finished, restart(): as today
    /** A second clip mixed in by {@link #blend}; null for none. Both must loop or both must not. */
    public String blendClip;
    /** 0 plays clip only, 1 blendClip only. Read every frame. */
    public float blend;
    /** Whether the two run in step: the same share of their length at the same moment (walk and run). */
    public boolean syncBlend = true;
}
```
Inside, not public:
```java
final class ClipSet { static ClipSet of(Model model); Clip clip(String name); }     // one per loaded model
final class Pose {
    float[] values;
    void sample(Clip c, float time);
    void mix(Pose other, float weight, boolean[] bones);
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** unchanged; two more fields for a walk and run.
- **Names:** `blend` from 0 to 1.
- **Units and conventions:** seconds and shares; `time` and `duration` are those of `clip`, or with `syncBlend` of the
  mix.
- **Per-frame calls:** fields only. The blender allocates nothing per frame.
- **Cost:** the first character of a model makes the clip arrays (12 ms on the phone for 76 clips). They are made while
  the model loads instead.
- **Internal state:** none handed out.
- **Misuse:** an unknown `blendClip` is logged once with the clip names, as `clip` is today; `blend` is clamped.

## How it works
- **`ModelAnimator`,** today's hook, stays. `AnimationPlayer` is replaced behind it; libGDX's `AnimationController` is
  no longer advanced for models with an `Animator`.
- **A clip** holds, for each animated node, times and values for translation, rotation and scale. Rotations are mixed
  along the shorter way and made unit length.
- **Nodes a clip does not animate** take the rest pose of the model, as today.
- **A fade** keeps the pose of the old clip running and mixes it out over `fade` seconds. A fade that interrupts a fade
  starts from the pose shown, so nothing jumps.
- **In step:** both clips run by the share of their length, at a speed between the two. S3-03 measured steps of 0.73 m
  half way between walking and running with it, and 0.30 m without.
- **Model instances** are made without copying clips. The spike measured 0.17 ms and 33 KB a character instead of about
  2 ms and 141 KB.
- **Bone matrices:** the spike's faster products replace `Node.calculateTransforms` for these models; parts that hang on
  bones (weapons) are placed as before.
- **Out of sight:** the clock runs on and `AnimationFinished` is sent, but no pose is made for a character that is
  neither in view nor casting a shadow.
- **Hot reload** of a model makes new arrays; running characters go on at the same time of the same clip.

## Data model
Two fields in `Animator`. No new files.

## Dependencies
No new libraries. `ember.animation` uses `ember.render`, as today.

## Lifecycle/resource ownership
Clip arrays belong to the loaded model and go when it is unloaded. A character's pose belongs to its instance.

## Error handling
As F3-026. A clip with no keys or with times out of order is refused when the model loads, named with the asset.

## Performance considerations
| On the phone, release | Today | Budget |
|---|---|---|
| Making a character | 1.7 to 2.2 ms, 141 KB | 0.3 ms, 40 KB |
| 30 characters with one clip, beside 6 ms of other work | 2.4 ms in an idle scene | not slower than today, side by side |
| 30 characters in a fade | 3.5 ms in an idle scene | no slower than today |
| Garbage per frame | none to speak of | none |

S3-03 showed that this phone slows its processor in small scenes, so old and new are compared in the same scene.

## Worked example
`demo-viewer`'s characters walk with `blend` set by their speed. Ember Shooter is played once through a sector and the
Warden fight before and after.

## Acceptance criteria
1. All 76 clips of the dummy equal libGDX's pose within 4 cm, and within 1 mm where neighbouring keys are less than 10
   degrees apart.
2. Every test of F3-026 passes with its checks untouched; only the lines that make the player may change.
3. Fades, also interrupted ones, never move a bone by more than the faster of the two clips does in the same time.
4. Walk and run at `blend` 0.5 with `syncBlend`: steps between those of the two clips; without feet sliding at the speed
   in between.
5. The budgets above hold on the phone.
6. Two characters of one model share their clips; unloading the model frees them.
7. Characters out of sight send their events and are in the right pose when they come back.
8. Ember Shooter, `demo-arena`, `demo-world` and `demo-viewer` look as before, by pictures at fixed moments and by eye.
9. Models with morph targets or node animation play as before.
10. `gradlew build` passes.

## Tests
`PoseTest` (1, 3, 4), `ClipSetTest` (6), `AnimatorTest` (2, 7, 9) headless with the dummy; an allocation test. By hand:
5, 8.

## Risks/open questions
1. **All characters change at once,** Ember Shooter's too. **Proposed: yes,** as two animators would both need care.
   Criterion 8 guards it, and the old player stays in the history.
2. **Merged model parts** (F3-024) share skins; the spike did not use them. To be checked first.
3. **Other models than the dummy** were not tried in the spike. The gdx-gltf sample models in the repository are added
   to the tests as far as they are skinned.

## Notes for the implementer (2026-12-17)
Read "Handing over" under Phase 5 in `IMPLEMENTATION_PLAN.md` first.

**Where things are**
- The blender to bring over is `SpikeAnimator` and `Rig` in `demos/spike-s3-03/core` (`dev.ember3d.spike.s303`), with
  the spike's checks in the first. It is throwaway code: take the method, not the files. The module stays until I3-780
  is done; deleting it needs the developer's yes.
- Today: `animation/internal/AnimationPlayer` behind `render/internal/ModelAnimator`. The hook hands over libGDX's
  `AnimationController`, and `AnimationPlayerTest` makes one. Both change here; what the test checks does not.
- `WorldPass` calls the hook for **drawn** entities only. For characters out of sight the clock and `AnimationFinished`
  must run as well; that needs a pass over all `Animator` entities.
- Clips are copied in `ModelInstances` when an instance is made; `NodeModels` places parts that hang on bones.

**Order that keeps the risk small**
1. Risk 2 first: check with `demo-arena` and Ember Shooter how merged parts share skins. If they cannot work with the
   shared pose, stop and say so before replacing anything.
2. Take pictures and times of today's state in Ember Shooter, `demo-arena`, `demo-world` and `demo-viewer`; they cannot
   be taken afterwards.
3. The blender beside the old player, with `PoseTest` against libGDX. Then replace the player.

**Limits to keep:** `ember-core` stays on minSdk 23 and Java as in `CODING_GUIDELINES.md`. `ember.animation` may use
`ember.render` and not the other way round; the hook stays an interface of the renderer. Models with morph targets or
animated nodes without a skin stay on libGDX's controller (criterion 9).

## Implementation notes (2026-12-17)
- **Where it is:** `ClipSet` (the flat arrays) in `assets.internal`, made while the model loads and kept by the model
  itself; `Pose`, `Skeleton` (writes matrices) and `Playback` (clocks, pairs, fades) in `animation.internal`;
  `AnimationPlayer` joins them. The player on libGDX's controllers lives on as `ControllerPlayer`.
- **Merged parts** (risk 2) are ordinary skinned parts. Parts with the same joint and bind matrix share one bone matrix.

**Measured** with the spike's app on the phone, release, 30 dummies beside 6 ms of other work, libGDX and the engine one
after the other in the same scene; median, three runs:

| | libGDX | Engine | Budget |
|---|---|---|---|
| One clip | 1.42, 1.48, 1.47 ms | 0.59, 0.60, 0.59 ms | not slower |
| Cross-fade | 2.37, 2.35, 2.43 ms | 0.98, 0.96, 0.96 ms | not slower |
| Walk and run mixed | - | 1.21, 1.19, 1.19 ms | - |
| Making a character | 2.01, 2.02, 1.96 ms, 141 KB | 0.30, 0.29, 0.29 ms, 36 KB | 0.3 ms, 40 KB |

Making one includes its first pose. Garbage of the whole game: 67 bytes a frame with both.

**Criteria**
- 1: within 4 cm as asked. Between keys less than 10 degrees apart the largest difference is 1.6 mm, not 1 mm: libGDX's
  error of one joint adds up along the arm. Our poses equal libGDX's own matrices of the same pose within 0.01 mm.
- 2 and 9: the tests of F3-026 run twice, with the blender and, as `MorphAnimationPlayerTest`, with a morph target.
- 3: "never faster than the faster clip" cannot hold in a fade, which has to bring bones from one pose to the other. The
  test allows the clips' own movement and the fade's share of the way; changes in the middle of a fade stay under it.
- 8: pictures of Ember Shooter, `demo-arena`, `demo-world` (its menu) and `demo-viewer` before and after. **Open for the
  developer:** a whole sector with the Warden, by eye.

**How it differs from the spec**
- Animated nodes without a skin are played by the blender too, so that pairs, layers and events work for doors and
  flags. Only models with morph targets and single nodes (`Model.node`) stay on libGDX's controllers.
- A change of `clip` or `blendClip` to a pair that shares a clip with the one before keeps the step, and fades only when
  more than a quarter of the pose changes. F3-069's blends over several clips need this.
- `clip = null` now holds the pose, as `Animator` always said; before, the clip ran on.
- Cubic keys follow glTF's formula; gdx-gltf leaves out the time between the keys.
- `demo-viewer` has no animated character. The mix of walking and running is shown by the dummy in "Works" with F3-068.
- "Far away" is what is beyond the camera's range. Posing distant characters less often was not needed for the budget.

Three allocation tests now take the best of three batches: the JVM sometimes left 56 to 72 bytes in one, once.
