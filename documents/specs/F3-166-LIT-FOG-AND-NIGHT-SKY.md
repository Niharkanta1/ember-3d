# F3-166 — Fog that catches the light, and a night sky

- Status: Implemented 2026-12-24 (approved by the developer 2026-12-23 with the proposed defaults; the result is not
  reviewed by the developer yet)
- Phase: 10
- Module / package: `ember.render`, editor
- Depends on: F3-153 (HDR), F3-155 (cascades, lamps with shadows), F3-156 (lists of lamps), F3-072, F3-124
- Tasks: I3-1635

## Goal
A dark scene with mood, seen from the ground or from above: mist that glows round lamps, rays between columns, a moon.

## Scope
**Lit fog** (`SEMIREALISTIC`)
- Along each ray, at half size, the fog adds up what sun, moon and lamps shine into it. It reads the cascades, the lists
  of lamps, and the shadows of lamps where they have one.
- Thickness: everywhere, thicker below a height, and moving with the wind in slow clouds.
- **`FogVolume`** (map object): a box or ball with fog of its own, soft at its edge: a cellar, a swamp, a spell.
- It lies over transparent things too: glass and particles ask for the fog at their depth.
- Lamps say how much they show in it: `fogAmount`, 0 to 1.

**Night sky** (both tiers, as it is drawn once into a picture and moved)
- Moon with size, phase and glow; stars that follow the hour; two layers of clouds that drift with the wind.
- The moon may be the light that casts shadows. With F3-124's day and night, sun and moon change over without a jump.
- **Shadows of clouds** that wander over the ground. They matter most from above, where the sky itself is not seen.

**From above:** ground mist hides nothing that matters. Fog above a set height is left out, so that a camera high up
does not look through it.

**Editor:** the parts *Lit fog*, *Moon and stars* and *Clouds* in the environment panel, `FogVolume` with handles; page
`guide/editor/environment.md`.

## Non-goals
Smoke that flows round things, clouds one can fly through, rain that wets the ground by itself, phones (F3-167).

## API sketch
```java
@PublicApi public final class LitFog {                   // renderer.litFog(), and "litFog" in environment files
    public boolean enabled;
    public float thickness = 0.05f;                      // a metre
    public float height = 3f;                            // where it has thinned to a third
    public float top = 100f;                             // none above this height
    public float uneven = 0.5f, forward = 0.7f;          // clouds in it; how much it shines towards the light
    public final Color color = new Color(Color.WHITE);
}
@PublicApi public final class FogVolume {                // component, map object
    public final Vector3 size = new Vector3(6f, 2f, 6f);
    public boolean round;
    public float thickness = 0.2f, edge = 1f;
}
```
```json
"litFog": { "thickness": 0.05, "height": 3 },
"moon":   { "yaw": 200, "pitch": 25, "size": 2.5, "phase": 1, "color": "#c8d8ff", "intensity": 0.8 },
"stars":  { "amount": 0.6 },
"clouds": { "cover": 0.4, "speed": 1, "shadows": 0.5 }
```

## Performance
2560 x 1440 on the reference PC: lit fog at most 1.2 ms GPU with 60 lamps and 8 volumes (S3-06 took 0.9 ms with 33 lamps
and none); sky with moon, stars and clouds at most 0.2 ms, shadows of clouds 0.05 ms.

## Fallback
`LOW_POLY` keeps fog by distance, fog on the ground and `LightCone`; `litFog` does nothing there until F3-167. Moon,
stars, clouds and their shadows work on both tiers.

## Acceptance criteria
1. The night temple of S3-06, made again as an environment file and a map, looks as in its picture, without changed
code. 2. A low-poly level seen from above, toon shaded, with 20 lamps: mist glows round each, and figures stay easy to
see. 3. Walking and turning show no crawling pattern and no steps at the edges of blocks; judged on a film.
4. No light comes through a wall from a lamp that casts shadows.
5. The edge of a `FogVolume` cannot be seen from outside or while walking in.
6. From evening to morning in 60 s nothing jumps, neither light nor shadows nor sky.
7. All values are set, undone, saved and played in the editor.

## Tests
`FogVolumeTest`, `NightSkyTest` (6: places and strengths by the hour), picture tests (1, 2, 4, 5), a film (3), the
editor check part `environment` (7), a timed run.

## Risks and questions
- Lit fog from the frame before would smooth it further, but it smears. **Proposed default:** no, only the pattern and
  the blur of S3-06.
- **Proposed default:** off unless an environment asks for it, so no present demo changes.

## Implementation notes (I3-1635, 2026-12-24)
**How it works**
- `LitFogCells` cuts what a view sees into cells (288 x 162 x 72 on *High*), thin ones near the camera. It fills them
  before the view is drawn, slab after slab, with `ember/lit_fog.frag`. Each cell then holds the light and the fog
  between the eye and its far side. Every material reads them at its own place (`ember/fog.glsl`), the sky too.
- A surface reads one slab nearer than itself, so no light from behind a wall gets in front of it.
- `NightSky` moves the clouds and turns the stars; `ember/night.glsl` draws them in the sky's shader. The sky and the
  shadows on the ground ask the same function for clouds, so a shadow lies where its cloud is.
- The moon is a second directional light. The brighter of sun and moon comes first and casts the shadows; where both
  are about as bright, shadows fade.

**Deviations**
1. **Cells instead of rays at half size.** They need no depth of the scene, and glass, particles and smooth edges get
   the right fog without work of their own. There is no pattern to blur.
2. `fogAmount` may go above 1 (to 10): in a bright low-poly level a weak lamp needs 4 for a clear glow.
3. Added: `LitFog.distance` (100 m), `GraphicsSettings.litFog` (1 to 3 by graphics level, 0 for none), `runFogChecks`.
4. The sky's light (F3-154) does not have the moon's glow, the stars and the clouds in it.
5. A world without any model has no lit fog. Pictures of probes and views without light have none either.
6. The panel has *Moon* and *Stars* as two parts, as the file does.
7. **Shadows of sun and moon fade within 4 degrees of the horizon,** on both tiers: flat ground lay half in its own
   shadow there. Clouds' shadows fade below 17 degrees and end at 6, because they raced over the ground as the sun sank.
8. In `shadow_maps.glsl` (F3-155) flat ground may be steeper to the light, for the same reason.

**Checked** (`gradlew :demos:demo-shaders:desktop:runFogChecks`, all passed; values are of 255)
| Criterion | Result |
|---|---|
| 1 | `map.temple` and `env.temple`, from files alone, beside the spike's picture: the same mood, with moon, stars, clouds, mist, lanterns, gate and wet tiles. Trees and stones stand elsewhere. Judged by eye |
| 2 | 20 lamps, `fogAmount` 4, seen from 22 m above: 8 brighter beside each lamp at least; figures differ from the ground by 36 at least |
| 3 | 120 frames of walking and turning in fog alone: 2 at most between two points side by side, 2 at most up and back |
| 4 | A lamp behind a wall: 1 at most in front of it |
| 5 | 7 at most between two points side by side at the edges, seen before black; 1.5 on the mean from frame to frame when walking in |
| 6 | 3,600 frames from 18:00 to 6:00: 1.5 at most on any part of 160 x 120 points; 1.6 on `LOW_POLY` |
| 7 | Editor check part `environment`: set, undone, done again, saved, and the played game has the file |

`NightSkyTest` checks places and strengths by the hour, `FogVolumeTest` the volumes and where the cells begin. The nine
pictures of `demo-shaders` on `LOW_POLY` are the same files, byte by byte.

**Time** (RTX 4070, 2560 x 1440, median)
| What | Graphics card | Budget |
|---|---|---|
| Lit fog with 60 lamps and 8 volumes | 1.0 ms | 1.2 ms |
| Moon, stars and clouds | 0.05 ms (the whole sky 0.17 ms) | 0.2 ms |
| Shadows of clouds | 0.01 ms | 0.05 ms |

At 320 x 180 x 80 cells, with every volume asked in every cell, the fog took 1.85 ms.

**Open**
- Criterion 3 was measured on frames, not judged on a film by a person.
- Not tried on AMD, Intel or a phone; phones are F3-167.
- Not reviewed by the developer yet, nor is the guide page.
- Full build with the Android apps and the check for old Android versions: 3,373 tests, 3 failed under load, all in
  `ember-nav` (`NavChangesBenchmarkTest`, `MeshObstacleSystemTest`, `NavStreamerTest`); its build alone passed
  afterwards. After the last small changes only the modules they touch were built again.
