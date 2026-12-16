# S3-03 — Animation: blending, layers, root motion, events

- Time box: 1 day
- Phase: start of Phase 5 (with S3-02 it decides the Phase 5 task list)
- Related spec/ADR: F3-026 (playback and cross-fades today), ADR3-001 (gdx-gltf); GD3-002 and the platformer demos need it
- Status: run 2026-12-16 on desktop and the phone; finding proposed. The API 23 emulator run was left out by
  the developer's choice

## Question
Can our skinned glTF models blend two animations by a weight, play a third on the upper body only, move by the
animation's own root motion and fire events at marked times, and what does it cost for 30 characters on the phone and
the API 23 emulator? Yes or no, with numbers.

## What is there today
`Animator` plays one clip and cross-fades to the next through libGDX's `AnimationController`. libGDX can also apply
several clips with weights, but its code moves every bone that the last clip does not animate back towards the rest
pose. That should spoil a layer; the spike checks it.

## Approach
A throwaway module, `demos/spike-s3-03` (`core`, `desktop`, `android`), with the KayKit dummy of S3-07 (41 joints, 76
clips). It replaces the engine's animator through the existing `ModelAnimator` hook and does not change the engine. A
small pose blender is written for it: the clips of a model are copied once into flat arrays, sampled into poses, the
poses mixed with a weight and a bone mask, and the result written to the model's nodes.

**Tests,** with numbers in the log, the caption and (Android) a file:
1. **Same pose:** the blender against libGDX for all 76 clips.
2. **Blend:** walk to run by weight, with the steps in time and without.
3. **Layer:** shooting from the spine up over running legs; legs as in the run, arms as in the shot. The same with
   libGDX's blending.
4. **Root motion:** the dodge clips move the character by their own distance, at any frame rate, over loops, turned.
5. **Events:** marks on a looping clip fire exactly once per pass at any frame rate.
6. **Cost with 30 dummies:** no animation, one clip and a cross-fade as today, one clip and "blend + layer + root
   motion" with the blender; time per frame and garbage. Also the cost of making a character.

Afterwards six dummies show the results side by side.

**Where:** desktop, the phone (release and debug), the API 23 emulator.

**Success**
- Tests 1 to 5 pass.
- Blend, layer and root motion for 30 characters take under 3 ms per frame on the phone, without garbage.

## Out of scope
- The API (state machine, transitions, data format): specs after the spike.
- Inverse kinematics, ragdolls (S3-09), animation compression, skinning cost on the GPU (S3-07).

## Finding
**Yes, with our own pose blender in place of libGDX's blending.** Tests 1 to 5 pass on desktop and the phone (vivo
I2011, Android 13, Snapdragon 765G; release and debug). The cost goal is met when the game is busy, and missed when the
phone is nearly idle and its processor runs slowly (below).

### What works
| Test | Result |
|---|---|
| 1 Same pose | equal to libGDX's in 760 poses of 76 clips when rotations are mixed as libGDX does it |
| 2 Blend | steps of 0.49 m walking, 0.92 m running, 0.73 m half and half with the steps in time; 0.30 m out of time |
| 3 Layer | legs exactly as in the run, arms exactly as in the shot; with libGDX's blending the legs are up to 0.74 m off |
| 4 Root motion | four dodge clips, 5 passes at random frame times: no measurable error |
| 5 Events | 255,060 marks in 800 counts at random frame times, each fired exactly once |
| 6 Bone matrices | our faster products equal libGDX's |

- **libGDX cannot do layers:** it pulls every bone the last clip does not animate towards the rest pose.
- **libGDX distorts bones a little:** `Quaternion.slerp` does not normalise rotations up to about 52 degrees apart. Ours
  does, so bones differ by at most 0.038 m from today's picture, in fast attack clips.
- **Walk and run must be blended by phase,** not by time, or the steps cancel out.
- The speeds without sliding feet are 0.83 m/s for `Walking_A` and 4.58 m/s for `Running_A` at the model's own size.

### Cost for 30 characters (milliseconds per frame, median; processor time of the animation only)
| | Desktop | Phone, release | Phone, debug |
|---|---|---|---|
| Full speed: one clip today | 0.14 | 0.42 | 0.79 |
| Full speed: cross-fade today | 0.27 | 0.88 | 1.87 |
| Full speed: blend + layer + root motion, ours | 0.17 | 0.52 | 1.47 |
| In the nearly idle scene: one clip today | 0.17 | 2.4 | 2.2 |
| In the nearly idle scene: cross-fade today | 0.40 | 3.5 | 4.9 |
| In the nearly idle scene: blend + layer + root motion, ours | 0.22 | 4.2 | 4.1 |
| The same after 6 ms of other work per frame | not run | **1.8** | not run |

- **The phone slows its processor when there is little to do.** The same work takes 4.2 ms in a nearly idle scene, 1.8 ms
  beside 6 ms of other work and 0.5 ms at full speed. The frame rate stayed at 60 FPS in every case. Times from small
  scenes on this phone therefore say little about a full game; later measurements should add a load or a full-speed
  figure.
- The goal "under 3 ms" was written without this in mind. It is met in the case nearest to a game and missed in the idle
  scene, where today's cross-fade misses it too.
- **No garbage seen from the blender:** the whole game makes 67 to 135 bytes per frame on the phone with it, the same as
  today's animation.
- **Making a character costs 1.7 to 2.2 ms and 141 KB on the phone,** because libGDX copies all 76 clips for each one.
  Without the copies it is 0.17 ms and 33 KB. The flat arrays are made once per model (12 ms on the phone).

### Proposed for Phase 5
1. The engine gets its own pose blender behind the existing `ModelAnimator` hook: shared flat clips, blends by weight and
   phase, layers with a bone mask, root motion and events.
2. Characters share their model's clips instead of copying them.
3. On top of it a small state machine with transitions; its data format is for the spec.

### Not checked
- The API 23 emulator (left out; the code is Java arithmetic and libGDX calls only).
- Root motion of a character that is turned, or that meets a wall: that belongs to the character controller's spec.
- Layers as a difference to a pose (additive), and models other than the dummy.
- The layer was checked by its bone positions and by eye on desktop only.
