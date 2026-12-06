# F3-026 — Skeletal animation playback

- Status: Implemented (I3-320, 2026-12-06; approved under the developer's standing approval of 2026-12-04, open
  questions taken as proposed)
- Phase: 2
- Module / package: `ember-core`:
  - `dev.ember3d.animation` (new): the `Animator` component and the `AnimationFinished` event;
  - `dev.ember3d.animation.internal`: playback;
  - `render.internal`: the world pass hook, and warm-up of the shadow and outline variants;
  - `ember.data`: registration;
  - `ember.app`: wiring.
- Depends on: F3-010 (models), F3-015 (outlines), F3-024 (part merging), F3-003 (components); spike S3-07 (the
  48-bone cap and the warm-up finding)
- Tasks: I3-320

## Goal
Characters move: an entity with a skinned glTF model plays the model's animation clips by name. It can cross-fade
between them, change speed, loop or play once, and hear when a clip ends. This is what the first game's player and
enemies need (run, idle, shoot, hit, death). Layers, state machines, root motion and keyed events are Phase 5.

## Scope
- **`Animator`** (component, `ember.animation`), next to a `Model`:
  - `clip`: the name of the clip to play (a glTF animation of the model). Changing it cross-fades from the current
    pose over `fade` seconds (default 0.2; 0 cuts). Null holds the current pose.
  - `loop` (default true): a clip that does not loop plays once and holds its last frame.
  - `speed` (default 1; negative plays backwards; 0 holds) and `paused`, both read every frame.
  - `restart()`: plays the current clip again from its start (an attack hit twice), with the same fade.
  - State the engine writes every frame, for gameplay to read:
    - `playing`: the clip being played, or null;
    - `time` and `duration`, in seconds;
    - `finished`: a clip that does not loop has ended. It is reset when a clip starts.
- **`AnimationFinished(int entity, String clip)`**: queued on the event bus when a clip that does not loop ends.
  Games use it for "death animation over, remove the body".
- **Time:** clips advance with the game's scaled frame time (`Time.delta()`): they stop while the game is paused and
  follow the time scale. They advance in the render phase, once per frame, so they are smooth at any frame rate.
- **Only drawn models animate.** A hidden model (`Model.visible = false`) keeps its pose and time until shown again.
- **Model changes:** when the entity's model instance is replaced (another asset, hot reload), the current clip starts
  again on the new instance without a fade.
- **Unknown clips:**
  - The clip is not played: `playing` stays null and `finished` stays false.
  - The problem is logged once per asset and clip, with the entity and the clip names the model has. Dev runs log too;
    a missing clip is content, not code, so nothing throws.
- **Data:** `Animator` is registered with the component registry, so prefabs can use it:
  `"Animator": { "clip": "Idle" }`.
- **Warm-up:** `materials().warmUp(world)` now also compiles the shadow (depth) and outline shader variants of the
  world's models, skinned ones included. In S3-07 these were compiled on the first frames that drew them, and fixed
  steps were dropped.
- **The bone cap:** 48 joints (`WorldPass.MAX_BONES`, S3-07). It is recorded here and in the `Animator` Javadoc.
  Models with more joints fail to draw, as gdx-gltf reports.

## Non-goals
- Clips from another file (animation libraries shared between characters, retargeting): Phase 5.
- Layers and masks (shoot while running), additive clips, blend trees, state machines, root motion, events keyed in
  the clip: Phase 5.
- Animating rigid node hierarchies of level models and morph targets. They may work through the same path but are not
  tested or promised.
- Animation of instanced models (instanced models are not skinned, F3-018).

## User-facing behaviour
Characters play their clips; changing `clip` blends smoothly.

## API sketch
```java
package dev.ember3d.animation;

@PublicApi public final class Animator {
    public String clip;
    public boolean loop = true;
    public float speed = 1f;
    public float fade = 0.2f;
    public boolean paused;
    // written by the engine every frame
    public String playing;
    public float time;
    public float duration;
    public boolean finished;

    public Animator();
    public Animator(String clip);
    /** Plays the current clip again from the start (with the fade). */
    public void restart();
}

@PublicApi public record AnimationFinished(int entity, String clip) { }
```

```java
// an enemy
world.add(e, new Model("model.dummy"));
Animator anim = world.add(e, new Animator("Running_A"));
// later, in a system
anim.clip = "Hit_A"; anim.loop = false;
events.on(AnimationFinished.class, f -> { if ("Death_A".equals(f.clip())) world.destroy(f.entity()); });
```

Internals (not public API): `render.internal.ModelAnimator`, the world pass's hook, called for each drawn entity with
its model instance and animation controller. It uses libGDX types only, no gdx-gltf types.
`animation.internal.AnimationPlayer` implements it; `EmberGame` installs it on the renderer.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** add an `Animator` with a clip name; set `clip` to change. Nothing to call each frame.
- **Names:** clip, fade, loop, speed: animators' words; clip names are Blender's action names.
- **Units and conventions:** seconds.
- **Per-frame calls:** none from the game. The engine's per-frame work allocates nothing. Starting a clip may allocate
  inside libGDX (a pooled `AnimationDesc`).
- **Cost:** libGDX's node animation per animated model per frame. It is measured with 60 animated dummies in spike
  S3-07 (see the implementation notes).
- **Internal state:** the controller and the listener stay in `animation.internal`.
- **Misuse:** an unknown clip is logged once, not thrown; a negative fade counts as 0.

## Data model
`Animator` fields as above. The state fields are written by the engine; in prefabs they are ignored defaults, as
`Mover`'s are.

## Dependencies
- `ember.animation` uses `ember.core`, `ember.ecs`, `ember.event` and `ember.render` (its internal hook), as
  `ARCHITECTURE.md` rule 3 allows. It also uses libGDX's `ModelInstance` and `AnimationController`.
- No gdx-gltf types outside `render.internal`. No new libraries.

## Lifecycle/resource ownership
The player keeps a small record per animated entity, dropped when the entity dies or loses its `Animator`. The
controllers belong to the model instances.

## Error handling
See "Unknown clips". A clip that cannot be applied (more than 48 joints) fails in gdx-gltf's shader, as before.

## Performance considerations
- One node pass per animated model per frame (libGDX). S3-07's measurements give a baseline of 60 skinned dummies
  with outlines at 60 fps on the phone after F3-024. This task re-measures them animated.
- The warm-up compiles about three more variants per skinned model (depth and outline), at load time.

## Worked example
The spike S3-07 arena with `Animator("Running_A")` on its 60 dummies: they run in place while following the flow
field. Tapping cycles the looks, as before.

## Acceptance criteria
1. A clip plays: node transforms change over time and `time` and `duration` follow.
2. Changing `clip` with a fade blends (both clips weigh in during the fade); a fade of 0 cuts.
3. `speed` and `paused` take effect at once; a paused game (delta 0) holds the pose.
4. A clip that does not loop ends: `finished` is true, one `AnimationFinished` is queued, and the pose holds.
5. `restart()` plays the clip again from the start.
6. An unknown clip logs once and plays nothing.
7. A replaced model instance starts the clip again; a removed `Animator` or a dead entity drops its record.
8. Warm-up compiles the depth and outline variants of the world's models.
9. Spike S3-07 with animated dummies runs on desktop and the phone (numbers in the notes).

## Tests
- `AnimationPlayerTest` (headless, a model built in code with two clips on one node): criteria 1-7.
- `WorldPassTest` or a new test: the hook is called for drawn entities only. Warm-up (criterion 8) needs a GL
  context; it is checked by the log line on desktop.
- The component listing tests: `Animator` registered.
- Spike run: criterion 9.

## Risks/open questions
1. Proposed: animation runs at the render rate with the scaled frame delta, not at the fixed step. A gameplay hit
   timed to a frame of a clip waits for Phase 5's keyed events, or uses `time`. Taken as proposed.
2. Proposed: hidden models pause their animation. Taken as proposed.
3. Risk: 60 animated skinned characters on the phone. S3-03's question (30 animated characters) is answered by the
   measurement here; if it is too slow, `kit.ai` can animate far enemies at a lower rate (a follow-up, not this
   task).

## Implementation notes (2026-12-06, I3-320)
- **Code:**
  - `ember.animation`: `Animator`, `AnimationFinished`.
  - `animation.internal.AnimationPlayer`: the `ModelAnimator` hook, on the gdx-gltf scene's own controller.
  - `render.internal`: `ModelAnimator`, `WorldPass` (the hook and warm-up), `GdxRenderer.setModelAnimator`.
  - `EmberGame` installs the player; `ComponentRegistry` registers `Animator`.
  - `Animator.restartCount()` is public so the player in `animation.internal` can compare it. It is read-only.
- **Warm-up found broken and fixed.**
  - The world pass was only created on the first drawn frame, so a `materials().warmUp(world)` call in a scene's
    `enter` did nothing. This is why S3-07 dropped fixed steps at start.
  - `GdxRenderer` now creates the world pass when its materials are configured and gives it the camera, lighting and
    clear colour (`WorldPass.setView`).
  - The warm-up updates the lights and sets the shadow map as the shadow pass does, so the variants match the frame.
  - It now compiles colour, shadow and outline variants, skinned ones included. In the spike:
    `Warmed up 4 shader variants (4 compiled) and 2 shadow variants`, at scene enter. After entering, only the
    instanced and decal variants compile; warming those up is a follow-up.
- **Tests:** `AnimationPlayerTest` (7) covers criteria 1-7. The component listings (`EngineContextTest`,
  `PrefabLibraryTest`, `ComponentSchemaTest`) include `Animator`.
- **Measured with spike S3-07**, now with `Animator("Running_A")` on the player and the 60 dummies (speeds 0.9-1.1):

  | Where | Render calls | Frame | Engine (overlay) | Dropped steps at start |
  |---|---|---|---|---|
  | Desktop, RTX 4070, vsync 180 Hz | 166 | 5.56 ms (180 fps) | 1.05 ms (0.69 ms unanimated) | 0 (9 before the warm-up fix) |
  | Developer's phone (RMX3461) | 166 | 16.6 ms (60 fps, vsync) | 14.7 ms | 22 (39 in S3-07) |

  Screenshots: `F3-026-desktop.png`, `F3-026-phone.png`. 61 animated skinned characters hold 60 fps on the phone.
  This is a first data point for S3-03's cost question (30 animated characters); S3-03 asks about the emulator,
  which was not measured here.
- **Deviations:**
  - `Animator.restartCount()` (above).
  - The world pass hook was not given its own unit test (it needs a GL context); the spike run covers it.
  - Warming up instanced variants is left for later.
