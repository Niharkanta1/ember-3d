# S3-09 — Ragdolls with xJolt

- Time box: 1 day
- Phase: start of Phase 5b (with S3-10 it decides the Phase 5b task list)
- Related spec/ADR: `../specs/GD3-002-PHYSICS-SHOOTER.md` (ragdoll enemies, risk 1), ADR3-005 (no xJolt type leaves
  `ember-physics`), F3-060 to F3-064 (the physics module), F3-067 (the pose blender)
- Status: run 2026-12-18 on desktop and the phone (release, three rounds); **finding accepted by the developer
  2026-12-18**, with the consequences as proposed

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
**Yes, with our own ragdoll; and 6 at once are over the phone's budget, 3 fit.**

**xJolt's `Ragdoll` cannot be used.** Its `RagdollSettings` has no way to set the skeleton, and Jolt needs one to make
the ragdoll. The spike builds its own instead: 12 capsules on the main bones (hips, spine, chest, head, upper and lower
arms and legs), joined by `SwingTwistConstraint`s with limits, with a `GroupFilterTable` so that a part does not meet its
neighbours. All of it goes through `BodyInterface`, as the engine's joints (`SceneJoints`) already do. No download.

**Driving the skinned model works.** The ragdoll is made from the pose of the frame in which it is asked for, inside
the engine's animation hook (`ModelAnimator`), and from then on writes the parts' poses to the bones; the other bones
follow their parents. The hand-over moves no bone (0.0000 m in every run). The skin follows without stretching or
twisting, on desktop and on the phone (`S3-09-desktop.png`: running, then thrown onto open ground; `S3-09-phone.png`).

**Cost per step of the physics, phone, release, no worker threads** (3 starts of 2 rounds each, 10 s a round; the
first 3 s, when everything falls, are as high or higher):

| | Median | p95 | Worst |
|---|---|---|---|
| 150 props on uneven ground and a ramp | 2.08–2.20 ms | 3.3–4.1 ms | 4.7–6.7 ms |
| the same and 6 ragdolls | 3.67–3.82 ms | 4.55–4.78 ms | 6.0–7.8 ms |
| the same and 3 ragdolls | 2.75–3.07 ms | 4.2–5.3 ms | 6.3–10.1 ms |

So **6 ragdolls cost about 1.6 ms a step and 3 about 0.75 ms**, against the planned 1 ms; the whole is 3.7 ms with 6,
against the planned 3. Writing the bones costs another 0.44–0.67 ms a frame for 6 (0.28–0.34 for 3) on the game's
thread: Java matrix work that can be made cheaper. On desktop: props 0.43 ms, with 6 ragdolls 0.67–0.70 ms, bones
0.035 ms.

The props alone cost more than S3-02's 200 bodies (1.4 ms): 67 of them were still awake after 10 s, because the spike
makes its bodies with xJolt's defaults and not with the engine's settings that put them to sleep (F3-060).

**Holding together:** the joints open by at most 0.085 m on the phone and 0.05 m on desktop, at the moment of a hard
landing, and close again. **Through the ground:** on open ground a part sinks at most 0.06 m below the ground's mesh.
In the heap of props, the **head** was pushed up to 0.63 m into the ground in some runs on the phone (0.12 m on
desktop): props falling on it push it through the mesh, which has no inside.

**Memory:** flat over 1100 ragdolls made, stepped and removed on the phone (128.1 to 128.0, 129.3 to 129.4, 131.6 to
131.6 MB resident).

**Surprises:** xJolt's ragdoll classes are there but cannot be used; and the bones' write-back on the phone costs a
third of what the ragdolls' physics costs.

## Consequences
Accepted by the developer 2026-12-18:
1. **Ragdolls in `ember-physics`, built on our own joints:** a `Ragdoll` component that names parts by bone, with sizes
   and limits from data, made from the model's pose of that frame. A spec in Phase 5b (step 4 of GD3-002). No xJolt type
   leaves the module.
2. **GD3-002's limit of ragdolls at once: 3 on the phone instead of 6** (6 on desktop by quality tier), the oldest
   removed first, and each removed or frozen when it falls asleep or after 4 s.
3. **The head and other parts in a heap:** faster checks for the head (Jolt's `LinearCast` motion quality), or ground
   with an inside (a height field, which S3-10 tries); to be settled in the ragdoll's spec.
4. **Writing the bones** without allocation and with fewer matrix products, measured again in the game.
5. **Spike code is not merged;** `demos/spike-s3-09` stays until the developer says it may be deleted.
