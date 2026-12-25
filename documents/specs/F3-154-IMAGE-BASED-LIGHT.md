# F3-154 — Light and reflections from the surroundings

- Status: Implemented 2026-12-24; approved by the developer 2026-12-23 with the proposed defaults
- Phase: 10
- Module / package: `ember.render`, `ember.assets`
- Depends on: S3-06, F3-153, F3-072 (sky)
- Tasks: I3-1610

## Goal
Metal reflects the place it stands in, and shade has the colour of what is around it.

## Scope
- **From the sky:** the environment's sky, drawn or from a picture, is turned into a cube for reflections (blurred by
  roughness) and one for soft light. It is made again when the sky changes by the hour, a face a frame.
- **HDR pictures:** `.hdr` files (Radiance, a simple format that we read ourselves) as sky and as light.
- **`ReflectionProbe`** (map object): a box in which a picture of the room, taken from its middle, gives the
  reflections. Between two boxes they blend over a margin. Box correction keeps the reflection of a wall at the wall.
- **Taken when loading** or by the editor into a file; never while playing, unless the game asks for one.
- **Editor:** probe as an object with a box, a button that takes its picture, a chrome ball to look at; a page
  `guide/editor/reflections.md`.

## Non-goals
Reflections of moving things, screen-space reflections, mirrors, bounced light baked into textures.

## API sketch
```java
@PublicApi public final class ReflectionProbe {          // component, map object
    public final Vector3 size = new Vector3(10f, 4f, 10f);
    public float margin = 1f, intensity = 1f;
    public String picture;                               // baked file, or null: taken when the map is loaded
}
@PublicApi public final class SkyLight {                 // renderer.skyLight()
    public float intensity = 1f, reflections = 1f;
    public void refresh();
}
```

## Performance
In the world pass at most 0.6 ms GPU more. One probe takes at most 30 ms while loading; the sky's cube at most 0.5 ms in
each of the frames in which it is made again. 16 probes: at most 50 MB.

## Fallback
On `LOW_POLY` the two ambient colours of F3-072 stay; probes are ignored without a warning.
F3-167 measures a small cube of the sky on the phone.

## Acceptance criteria
1. Balls of roughness 0 to 1 and metal 0 and 1 agree with a Blender render of the same sky within a set tolerance.
2. A chrome ball carried from a red room into a blue one changes over the margin, without a jump.
3. Skies of the clock (F3-136) change the light from morning to night, and no frame is late by it.
4. A probe taken in the editor is the same after loading.
5. A damaged `.hdr` file is named in the log, and the drawn sky is used.

## Tests
`HdrFileTest` (5), `ProbeBlendTest` (2), picture tests (1, 2), the editor check part `probes` (4), a timed run (3).

## Risks and questions
- gdx-gltf's `IBLBuilder` makes cubes only for its own simple sky. We reuse its shader terms, not its builder.
- **Proposed default:** each object uses the probe that its middle is in, not one for each pixel.

## Implementation notes (I3-1610, 2026-12-24)
- **One cube for each surrounding**, 256 points a side: levels 0 to 5 are blurred for roughness 0 to 1 (GGX), the
  sixth (4 x 4) holds the light on matt surfaces. `Surroundings` makes them; `ember/surroundings.glsl` reads them.
- **The sky** is drawn into it without the sun's disc, which is a light of its own. After a change six frames draw a
  side each and six blur one each; then the new cube takes the old one's place. A jump (another environment) is done at
  once.
- **How much is reflected** is a new fit to the GGX integral (0.006 off on the mean). The usual one by Karis was 0.08
  off, and up to 0.43. Light that goes from facet to facet is summed up as Blender does.
- **Probes** are taken in the frame in which they are first drawn, twice: the second picture has the light of the first.
  A place's share of a box goes from 1 to 0 over the margin; the smaller box comes first; the strongest two are mixed.
- **An environment with `ambient` and no `sky`**, such as a cave, keeps its two colours; areas blend between both.
- **Cartoon shaders** (`ember.toon`, `ember.ground`) keep the ambient colours on every tier.
- **`.hdr`** is a manifest type `texture`; `*.probe.hdr` is `binary`. The importer takes `.hdr` too.
- Models that are drawn together get a group for each box, with the strongest probe alone. The checks
  look at a metal plate in each room for it: red in the red one, blue in the blue one.

**Deviations**
1. `ReflectionProbe.picture` is empty rather than null without a file, as in other components.
2. Added: `Renderer.probePicture(world, entity)` for the editor, and `runSurroundingsChecks`.
3. `SkyLight.refresh()` takes the probes again; the sky follows by itself.
4. Under a sky the `ambient` colours of an environment do nothing on `SEMIREALISTIC`, but for cartoon shaders.

**Checked** (`gradlew :demos:demo-shaders:desktop:runSurroundingsChecks`, all passed)
| Criterion | Result |
|---|---|
| 1 | Twelve balls against Blender 5.3 (Cycles, `render_surroundings.py`): metal 2.6 to 3.7 and paint 1.1 to 1.6 of 255 off on the mean; allowed are 6 |
| 2 | Red to blue over the margin of 1 m: the largest of 159 steps is 4 % of the change; outside the margin 1 % at most |
| 3 | Morning, noon and night differ; in a day of two minutes the light moves by at most 1.1 of 255 in a frame |
| 4 | Editor check part `probes`: placed, box dragged, picture taken; the ball has the same colour from the file, and a second picture is the same file |
| 5 | The log names the damaged file and the row it ends in; the sky is drawn |

The nine pictures of `demo-shaders` on `LOW_POLY` are the same files, byte by byte.

**Time** (RTX 4070, 2560 x 1440)
| What | Measured | Budget |
|---|---|---|
| World pass with the balls, which cover about a sixth of the picture | 0.02 ms more | 0.6 ms |
| A frame that makes a side of the sky's cube | 0.19 ms more (median) | 0.5 ms |
| Longest frame under a sky that changes | 6.9 ms; 5.8 ms under one that stays | none late |
| One probe while loading | 8 to 27 ms, by how busy the computer was; the first also compiles its shaders | 30 ms |
| 16 probes and the sky, reckoned | 46 MB | 50 MB |

The card's timer shows up to 4.9 ms for single frames under a changing sky. Whole frames are no longer for it: the timer
also counts the card waiting for the processor.

**Open**
- Not measured on the small Radeon, nor in a scene that fills the picture with realistic materials.
- No game with rooms uses it yet; `demo-tps` (I3-1710) will.
- `ember.emissive` with `toon` = 1 is lit by the surroundings like a realistic material.
- The guide page is not reviewed by the developer yet.
- Full build: 3,342 tests, 2 failed under load, `NavChangesBenchmarkTest` and `NavStreamerTest`; `ember-nav` passed twice
  when run alone. The Android apps were built.
- **The build still ends with an error, from before this task:** the check for old Android versions
  (`:tools:android-api-check:lintDebug`) finds `StringBuilder.isEmpty()` in `demo-sim`'s `Hud.java`, lines 373 and 460
  (I3-1590). Android below 15 may not have it. Fixed on 2026-12-24, before
  I3-1620.
