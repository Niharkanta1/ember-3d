# F3-158 — Smooth edges, depth of field and motion blur

- Status: Implemented 2026-12-24 (approved by the developer 2026-12-23 with the proposed
  defaults; the result is not reviewed by the developer yet)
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

## Implementation notes (I3-1650, 2026-12-24)
**How it works**
- `Multisampled` is the scene with 2 or 4 samples of each pixel. libGDX has no call for such textures, so the desktop
  launcher gives one to `EngineConfig.multisample` (`MultisampleTextures`); without it, as on Android, there is one sample.
- At the end of the world pass `ember/resolve.frag` makes one colour of the samples; each counts the less the brighter it
  is. The depths are copied. The first pass (F3-157) is drawn with the same number of samples.
- `pbr.glsl` makes a surface rougher where its direction turns a lot within a pixel (after Tokuyoshi and Kaplanyan).
- `ember.fxaa` comes from the settings, right after the tone map, unless the game has it in its own list.
- `ember.focus` spreads the picture at half size over 32 points of a disc; `ember.motion` takes 12 points along the way a
  place has moved, worked out without the camera's place, so that it stays exact far from the middle of the world.

**Deviations**
1. `LOW_POLY` starts with one sample and without `fxaa`, so that its pictures stay as they are.
2. Added: `GraphicsSettings.depthOfField` and `motionBlur`, `EngineSettings.applySmoothing` and `saveSmoothing` with the
   keys `graphics.samples`, `.fxaa`, `.depthOfField` and `.motionBlur`. Each graphics level has values of its own, so a
   game that lets the player change the level calls `applySmoothing` after it.
3. No samples and no `fxaa` with `ember.pixelate`: large pixels are to have hard edges.
4. No motion blur on a cut: the first picture, faster than 250 m/s, or a turn of more than 32 degrees in one.
5. The checks of F3-155, F3-156, F3-157 and F3-166 compare pictures point by point and now run with one sample.

6. `demo-shaders` has `ember.fxaa` on key 0. It is a low-poly demo, so focus and motion blur are in no demo until
   `demo-tps` (I3-1710).

**Checked** (`gradlew :demos:demo-shaders:desktop:runLensChecks`, all 10 passed; with `-Psize=LOW_POLY` all 4)
| Criterion | Result |
|---|---|
| 1 | How far a bar's edge is off a straight line: 0.20 pixels with one sample, 0.11 with two, 0.07 with four, 0.04 with `fxaa` alone. No point is darker than the bar or brighter than the sky |
| 2 | Polished rods 30 m away, three pixels thick, 90 frames of slow walking: a rod's light is 7.5% off its mean. Without the change in `pbr.glsl` it is 118% |
| 3 | 24 changes while playing: no error, the same picture after, no frame buffer left over. `RenderTargetsTest` counts every texture and buffer |
| 4 | 12,774 points of a thing in the hand: 0 of 255 off while the camera turns and the world blurs. A camera that stands still blurs nothing |
| 5 | Water, a see-through window and a soft particle with 1 and 4 samples: 0.24 of 255 on the mean, only edges differ |

`CameraMotionTest`, `GraphicsSettingsTest` and `EngineSettingsTest` check the rest. The nine pictures of `demo-shaders` on
`LOW_POLY` are the same files, byte by byte. The checks for lights, shadows, HDR, surroundings, fog and occlusion and the
editor's part `environment` passed. Full build with the Android apps and the check for old Android versions: 3,391 tests,
none failed. In the run before, a time limit in `ember-nav` failed under load (it passed alone) and `ShadersDemoTest`
asked for the new effects (deviation 6).

**Time** (`runLensChecks -Psize=2560x1440`, RTX 4070, the temple of S3-06 at 2.8 to 2.9 ms, medians of three rounds)
| What | More | Budget |
|---|---|---|
| 2 samples | 0.5 ms | |
| 4 samples | 0.8 to 0.9 ms | 1.2 ms |
| `fxaa` | 0.0 to 0.1 ms | 0.2 ms |
| `ember.focus` | 0.2 to 0.35 ms | 0.7 ms |
| `ember.motion` | 0.0 to 0.14 ms | 0.4 ms |

**Open**
- Depth of field and motion blur take what is right before the camera (near layer) as very close: it is blurred by
  `ember.focus`, never by `ember.motion`.
- Under a box that floats 20 cm above the ground a light seam one to two pixels wide shows between its contact shadow and
  its shadow from the map (F3-155, F3-157). Seen here, not made here.
