# F3-068 — Animation layers, root motion and events

- Status: Implemented 2026-12-17
- Phase: 5
- Module / package: `ember-core` (`ember.animation`, `ember.assets`), `kit-gameplay` (`kit.character`)
- Depends on: F3-067, F3-064 (`takeMotion`), S3-03
- Tasks: I3-780

## Goal
A character shoots while it runs, a dodge or a climb moves it exactly as far as the clip shows, and a footstep is heard
when the foot comes down.

## Scope
- **`AnimationLayer`:** a second clip on part of the body, over what `Animator` plays.
- **Root motion:** the movement of a clip's root bone, given to the game for each fixed step instead of being drawn.
- **Events:** names at moments of a clip, sent once on every pass.
- **Clip files:** `*.clips.json` beside a model says where events are, which clips have root motion and which bones make
  up a mask.

## Non-goals
- More than one layer on a character; additive layers; blending root motion of two layers.
- Editing clip files with a timeline in the editor. They are written by hand, with hot reload.
- Inverse kinematics: feet on slopes are not bent to the ground.

## User-facing behaviour
```json
{ "version": 1, "model": "model.dummy",
  "masks": { "upper": { "from": ["spine"] }, "arms": { "from": ["upperarm.l", "upperarm.r"] } },
  "clips": {
    "Running_A":      { "events": [ { "at": 0.10, "name": "step" }, { "at": 0.45, "name": "step" } ] },
    "Dodge_Forward":  { "rootMotion": true },
    "Throw":          { "events": [ { "at": 0.35, "name": "release" } ] } } }
```
```java
AnimationLayer upper = world.add(hero, new AnimationLayer("upper"));
upper.play("1H_Ranged_Shoot");                         // fades in, plays once, fades out; the legs run on
events.on(AnimationEvent.class, e -> { if (e.name().equals("step")) sound.play("step"); });
```

## API sketch
```java
@PublicApi public final class AnimationLayer {
    public AnimationLayer() { }
    public AnimationLayer(String mask) { this.mask = mask; }
    /** A mask of the model's clip file, or the name of a bone: that bone and all below it. */
    public String mask;
    public String clip;             // null: the layer fades out
    public boolean loop;
    public float speed = 1f, fadeIn = 0.1f, fadeOut = 0.15f;
    public float weight = 1f;       // of the whole layer
    public boolean finished;        // written by the engine
    /** Plays a clip once from its start, also when it is the one playing. */
    public void play(String clip);
}
/** Takes the root motion of the entity's clips out of the picture and collects it per fixed step. */
@PublicApi public final class RootMotion {
    public String bone;                              // null: the clip file's, or the topmost bone of the skin
    public boolean vertical;                         // whether up and down belong to it too
    /** Written every fixed step: movement in the entity's own space, in metres, and turn around Y in degrees. */
    public final Vector3 step = new Vector3();
    public float turn;
    public boolean active;                           // a clip with root motion is playing
}
/** A named moment of a clip was passed. Layers send them as well. */
@PublicApi public record AnimationEvent(int entity, String clip, String name) { }
```
`CharacterControllerSystem` uses it by itself: while `RootMotion.active`, it moves by `step` and `turn` as with
`takeMotion`. Without `vertical` gravity goes on, so a dodge over an edge falls.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** a layer is one component and `play`; root motion one component and a word in the clip file.
- **Names:** layer, mask, root motion and event as elsewhere.
- **Units and conventions:** `at` in seconds of the clip; `step` in metres in the entity's space, scale included.
- **Per-frame calls:** `play` any time; no allocation except the event when it is sent.
- **Cost:** a layer costs one more clip and a mix; S3-03: 0.52 ms for 30 characters at full speed with everything on.
- **Internal state:** masks are shared and not handed out.
- **Misuse:** see "Error handling".

## How it works
- **Order:** clip and blend (F3-067), then the layer over its bones by weight, then root motion is taken out.
- **Root motion belongs to the fixed step,** but poses are made when drawing. For an entity with `RootMotion` the clock
  therefore runs in `FIXED`, before the character; drawing shows the pose between two steps, as transforms are shown.
  Other characters keep the frame's clock, as today.
- **The movement of a step** is the root's place at its end less that at its start, through the end of a loop if needed.
  So the sum is exact at any frame rate, as measured in S3-03.
- **In a fade** the movements are mixed by the same weight as the poses.
- **The drawn root** stays at its first place on X and Z, and on Y with `vertical`.
- **Events:** each pass from one time to the next sends the marks in between, also backwards, over the loop and with a
  long frame. The start belongs to the pass, the end to the next one. In a blend only the heavier clip sends; in a fade
  the new one.
- **Characters out of sight** send events and move too.

## Data model
- Manifest type `clips` (exists since Ember2D, loaded as plain JSON so far): `*.clips.json`, found by its `model`.
  Read with checks and all problems at once, as other data files. Hot reload.
- Components `AnimationLayer` and `RootMotion`.

## Dependencies
No new libraries. `kit.character` reads `RootMotion` from `ember.animation`.

## Lifecycle/resource ownership
Clip files belong to their asset group. A mask is worked out once per model and file.

## Error handling
- Clip file, all at once, with the file's name: unknown model, clip, bone or key; a time outside the clip; two masks
  with one name; another version.
- Logged once: a mask that is neither in the file nor a bone (with the names there are), an unknown clip in a layer,
  root motion without a bone to take it from.

## Performance considerations
On the phone, release, beside 6 ms of other work: 30 characters with clip, blend, layer and root motion at most 2.5 ms a
frame (S3-03 measured 1.8). No garbage from poses.

## Worked example
A dummy in `demo-physics`' "Works" runs and throws balls from its upper body; its dodge uses root motion, also towards a
wall. Steps make dust.

## Acceptance criteria
1. With a layer on "upper", leg bones are exactly as without it, and arm bones exactly as in the layer's clip at weight
   1.
2. Fading a layer in and out moves no bone by jumps. `play` during a play starts again.
3. A dodge moves the character by the clip's distance within 1 mm at 30, 60 and 144 frames a second, over loops and at
   any facing; with a scale of 1.3, 1.3 times as far.
4. Root motion along a wall and into it ends at the wall, on slopes it follows the ground (F3-064).
5. In 100 000 passes at random frame times every event is sent exactly once, also backwards and for long frames.
6. Events and root motion work for characters out of sight.
7. All problems under "Error handling" are reported as described; a changed clip file works at once.
8. The budget holds on the phone. Characters without the new components cost and look as after F3-067.
9. `gradlew build` passes.

## Tests
`LayerTest` (1, 2), `RootMotionTest` (3, 6), `AnimationEventTest` (5, 6), `ClipFileTest` (7) in `ember-core`;
`RootMotionMoveTest` in `kit-physics` (4). By hand: 8 and the demo.

## Risks/open questions
1. **One layer only.** **Proposed: yes.** Two need rules for who wins; nothing planned needs them.
2. **Events in a file beside the model** rather than markers in Blender: glTF does not carry pose markers. **Proposed:
   yes.** The add-on could write the file from Blender's markers later.
3. **A clock in `FIXED`** for characters with root motion is the one thing the spike did not try in this form.

## Notes for the implementer (2026-12-17)
Read "Handing over" under Phase 5 in `IMPLEMENTATION_PLAN.md` first.

**Where things are**
- `AssetManifest.Type.CLIPS` loads a `JsonValue`, and `ManifestTool` gives `hero.clips.json` the ID `anim.hero`. Both
  stay. What is missing is the reader with its checks. `ember.animation` may use `ember.assets`, not `ember.data`.
- The spike's layer, root motion and events are in `Rig` and its `Player` (see F3-067's notes).
- `CharacterController.takeMotion` is in the character's own space, +Z forward, as `step` is. Walls, slopes and steps
  count in it already; `ControllerTest` and `WallTest` have cases.

**Settled here**
- **Falling during root motion:** `takeMotion` replaces falling too, and climbing needs that. So the controller treats
  a clip's motion without `vertical` on its own: the way over the ground from the clip, the height by gravity. With
  `vertical` it is `takeMotion` as it is. A call to `takeMotion` by the game in the same step wins.
- **Order in `FIXED`:** the system that runs the clock and writes `step` comes before `CharacterControllerSystem`,
  which comes before `PhysicsSystem`. Systems of one phase run in the order they were added; say so in the Javadoc.
- **`step` is a movement of one step.** A frame with no step sends none, one with several sends each.
- **Test data** are the KayKit dummy's dodge clips; the bone `root` carries their movement.

**Tests:** criterion 4 uses `Ground` and `CharacterMoves` of `kit-physics`. The allocation test of F3-067 is extended.
**After this task** ask the developer whether `demos/spike-s3-03` may be deleted.

## Implementation notes (2026-12-17)
- **Where it is:** `AnimationLayer`, `RootMotion`, `AnimationEvent` and `RootMotionSystem` in `ember.animation`. Behind
  them in `animation.internal`: `Characters` (one per world, shared by the fixed step and the drawing), `Character` (what
  one entity plays), `ClipFile` and `ClipFiles` (reading, masks), `RootBone`. `AnimationPlayer` now only joins them to
  the renderer.
- **A game adds `RootMotionSystem`** before `CharacterControllerSystem`. Without it the clips of an entity with
  `RootMotion` run with the frame, nothing moves, and one line in the log says so.
- **Every stretch a clock covers** is told to the character once, split at the end of a loop. Events and root motion
  both come from these stretches, so neither can be lost or counted twice.
- **`step` is in the entity's space after `turn`,** as `takeMotion` expects it.

**Measured** with the spike's app on the phone, release, 30 dummies beside 6 ms of other work, the fixed steps included;
median, three runs:

| | Now | Budget, or F3-067 |
|---|---|---|
| Walk and run mixed, layer, root motion, events | 1.68, 1.66, 1.69 ms | 2.5 ms |
| Walk and run mixed | 1.26, 1.26, 1.26 ms | F3-067: 1.21, 1.19, 1.19 |
| Cross-fade | 1.01, 1.03, 1.01 ms | F3-067: 0.98, 0.96, 0.96 |
| One clip | 0.67, 0.66, 0.67 ms | F3-067: 0.59, 0.60, 0.59 |

**Criteria**
- 8: the budget holds. Characters without the new components cost 2 to 3 microseconds more each than after F3-067; the
  clips measured now also have events.
- The others are covered by `LayerTest`, `RootMotionTest`, `AnimationEventTest`, `ClipFileTest` and
  `RootMotionMoveTest`. Over an edge, the round foot of the capsule costs about 15 mm of the way.

**How it differs from the spec**
- **In a fade** movements are mixed only between clips that have root motion. Otherwise a dodge that fades in from a run
  would go less far than its clip, against criterion 3.
- `active` is true in the step in which the clip ends, and false from the next one on.
- **The clip file may have `"root": "bone"`.** The spec names it under `RootMotion.bone` but not in the file's format.
- **A clip file with problems is still used** without the parts that are wrong; the log lists all of them at once.
- At the end of a loop, marks at 0 and at the clip's full length are the same moment. Both are sent there.
- The worked example dodges backwards: in KayKit's clips that one goes furthest (0.65 m; forward is 0.25 m).

**After this task:** `demos/spike-s3-03` has served. Deleting it needs the developer's yes.
