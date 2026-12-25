# F3-155 — Shadows near and far, and shadows of lamps

- Status: Implemented 2026-12-24 without the contact shadows, which moved to I3-1640 (approved by the developer
  2026-12-23 with the proposed defaults; the result is not reviewed by the developer yet)
- Phase: 10
- Module / package: `ember.render`
- Depends on: S3-06, F3-013, F3-073
- Tasks: I3-1620

## Goal
Shadows are sharp at one's feet and still there at 150 m, and a torch in a dark hall casts them too.

## Scope
- **Cascades for the sun:** 2 to 4 maps, split by distance, fixed to texels so that edges do not swim, with a soft
  change from one to the next. The far ones are drawn every second frame when the sun stands still.
- **Spot lights with shadows:** `castsShadows` on `SpotLight`; an atlas of 4096 with up to 8 places, given to the lights
  that matter most on the screen.
- **Point lights with shadows:** up to 2, six places each, at `HIGH` only.
- **Softness by distance:** sharp where the thing touches the ground, softer away from it.
- **Contact shadows** (moved to I3-1640, see the notes): a short search in the depth picture for the last 20 cm, which maps miss.
- Settings per `GraphicsLevel`; the editor draws the cascades in colours on request; `guide/editor/environment.md`.

## Non-goals
Shadows of transparent things in colour, shadow volumes, ray tracing.

## API sketch
```java
// new in Lighting
public int cascades;                                     // 0: by graphics level
public float cascadeSplit = 0.7f;                        // 0 even, 1 mostly near
public float contactShadows = 0.2f;                      // metres, 0 is off; comes with I3-1640
// new in SpotLight and PointLight
public boolean castsShadows;
public float shadowImportance = 1f;
```

## Performance
Four cascades of 2048 and 8 spots: at most 1.8 ms GPU and 1.2 ms CPU with 300 casters. Things outside a cascade are not
drawn into it.

## Fallback
`LOW_POLY` keeps the one map of F3-013. `castsShadows` on lamps does nothing there; F3-167
measures the shadow of one lamp on the phone.

## Acceptance criteria
1. A walk and a slow turn show no swimming edges; judged on a difference of pictures with the camera moved by one texel.
2. At the border of two cascades no line can be seen, on flat ground and on a wall.
3. The gap between a thing and its shadow is at most 1 cm at 3 m, for boxes, people and walls (as in F3-077).
4. With 20 lamps that want shadows, the 8 that matter most get them, and none flickers between having one and not.
5. Skinned, instanced and cut-out models cast the right shadow in all of them.

## Tests
`CascadeTest` (splits, fixed to texels), `ShadowPlacesTest` (4), picture tests (2, 3, 5), a run (1).

## Risks and questions
- The engine's bias was tuned for one map (F3-073). Each cascade needs its own, by the size of its texels.
- **Proposed default:** gdx-gltf's `numCSM` shader part is replaced by ours, as it has no soft change and no bias of
  its own.

## Implementation notes (I3-1620, 2026-12-24)
**How it works**
- `ShadowMaps` keeps two pictures of depths: one for the sun with 2 x 2 maps, one of 4096 x 3412 for lamps with 8 places
  for spot lights (1024 each) and 2 x 6 for point lights (682 each). The second is made when a lamp first wants a shadow.
- `Cascades` places the sun's maps. Each keeps its size while the camera turns and moves by whole points. Maps 3 and 4
  are drawn every second frame while the sun stands still.
- `ShadowPlaces` gives lamps their places by light, `shadowImportance` and distance. A lamp must matter 1.3 times as much
  to take a place; the shadows change over in a quarter of a second. `Flicker` does not count.
- `ember/shadow_maps.glsl` reads both. The bias follows the size of a map's points and the slope of the surface.
- Each thing that casts a shadow knows which maps it is in, and is drawn into those alone; so does each copy of an
  instanced model.
- Levels: 2, 3 or 4 maps up to 60, 100 or 150 m; 2, 4 or 8 spot lights; point lights at `HIGH` only.
- A probe's picture has the maps around the probe.

**Deviations**
1. **Contact shadows are not built.** They read the depth of the first pass, which F3-157 brings. `Lighting` has no
   `contactShadows` until then. (Built with I3-1640, 2026-12-24.)
2. Edges get softer with distance for the sun only. Lamps have an even, narrow edge.
3. A spot light's shadow is at most 160 degrees wide. Beyond that the light has none.
4. Added: `GraphicsSettings.cascades`, `cascadeDistance`, `spotShadows`, `pointShadows`, the view `RenderLook.CASCADES`
   and `runShadowChecks`.
5. On `SEMIREALISTIC`, `shadowSoftness` 0, 1, 2 is the sun as wide as it is, twice and four times.

**Checked** (`gradlew :demos:demo-shaders:desktop:runShadowChecks`, all passed)
| Criterion | Result |
|---|---|
| 1 | 60 steps of about a point and a slow turn of 3 degrees, seen by a second camera that stands still: at most 1 of 255 changes |
| 2 | Lit ground and wall: at most 1 of 255 off. A shadow 130 m long through all maps: 1 of 255 off inside, 0 outside |
| 3 | Gap at 3 m: 0.4 cm for a box, a skinned column and a wall |
| 4 | 20 lamps, camera walking past: at most 3 of 255 change in a frame; `ShadowPlacesTest` checks who gets a place |
| 5 | Skinned, instanced and cut-out models in the sun's, a spot light's and a point light's maps: full shadow behind them, full light through the holes. Seen from the lamp, no point is in shadow |

The nine pictures of `demo-shaders` on `LOW_POLY` are the same files, byte by byte.

**Time** (RTX 4070, 2560 x 1440, 300 casters, medians of three rounds)
| What | Measured | Budget |
|---|---|---|
| Graphics card, sun and 8 spot lights | 0.6 ms more than without shadows | 1.8 ms |
| Processor, the same | 0.4 ms more | 1.2 ms |

**Open**
- Not measured on the small Radeon, nor with two point lights.
- Criterion 3 was checked with the skinned column in place of a person.
- A lamp inside its own model is shaded by it from 10 cm on: put the light outside. The guide says so.
- Models whose shader moves them (grass) cast the shadow of the unmoved shape, as before.
- Not reviewed by the developer yet, nor are the guide pages.
- Full build with the Android apps and the check for old Android versions: 3,352 tests, 1 failed under load,
  `NavChangesBenchmarkTest`; the build of `ember-nav` alone passed afterwards.
