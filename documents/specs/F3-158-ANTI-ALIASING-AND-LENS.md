# F3-158 — Smooth edges, depth of field and motion blur

- Status: Ready for review; written 2026-12-23, not reviewed by the developer yet
- Phase: 10
- Module / package: `ember.render`
- Depends on: S3-06, F3-153, F3-157
- Tasks: I3-1650

## Goal
No stairs at edges and no sparkle on metal, and the two lens effects that shooters use for aiming and speed.

## Scope
- **MSAA** 2x or 4x of the HDR scene target, resolved with weights so that bright edges stay smooth.
- **Sparkle:** roughness is raised where normals change quickly within a pixel.
- **`ember.fxaa`**, one post effect of our own, for what MSAA does not reach (cut-out leaves, shader edges) and as the
  only one on weak computers.
- **Depth of field:** `ember.focus`, sharp at a distance and between two limits, blurred before and behind; used when
  aiming and in talks.
- **Motion blur:** `ember.motion`, from the camera's own movement by depth. The thing in the hand (near layer) stays
  sharp.
- Player settings for all three with keys in `settings.json`; motion blur is **off by default**. The editor's post list
  offers them; `guide/editor/environment.md`.

## Non-goals
Anti-aliasing over time (TAA), upscaling (DLSS, FSR), blur of single moving things: they need the movement of every
pixel, which no pass draws yet.

## API sketch
```java
// GraphicsSettings, new
public int samples;                                      // 1, 2 or 4
public boolean fxaa;
// post effects, set as all others (F3-014)
effects.add("ember.focus").set("distance", 6f).set("range", 2f).set("blur", 1f);
effects.add("ember.motion").set("strength", 0.5f);
```

## Performance
4x MSAA at most 1.2 ms GPU more, FXAA 0.2 ms, focus 0.7 ms, motion 0.4 ms. Not all of them have to fit at once: focus
and motion count towards aiming and running, and each is measured on its own.

## Fallback
`LOW_POLY` may use `samples` on the desktop and `ember.fxaa` anywhere; focus and motion need `SEMIREALISTIC`.

## Acceptance criteria
1. A fence of thin bars against a bright sky shows no stairs at 4x, and no dark rim.
2. A rough metal grid at 30 m does not sparkle while the camera walks.
3. Changing `samples` while playing works without a restart and leaks no target.
4. The weapon in the hand is never blurred by motion; with focus on a target it may be.
5. Particles, water and see-through windows, which read the depth, still work with MSAA.

## Tests
Picture tests (1, 4, 5), a difference of pictures along a run (2), `RenderTargetsTest` (3).

## Risks and questions
- **Proposed default:** no TAA. It hides the most sparkle but smears, and it needs the previous pose of every bone. If
  leaves and wires still flicker in `demo-tps`, it becomes a spec of its own.
