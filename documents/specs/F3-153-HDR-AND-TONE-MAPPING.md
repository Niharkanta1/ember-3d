# F3-153 — Light brighter than white: HDR, exposure and tone mapping

- Status: Implemented 2026-12-23
- Phase: 10
- Module / package: `ember.render`
- Depends on: S3-06, F3-014 (post effects), F3-124 (environments)
- Tasks: I3-1600

## Goal
Lamps, sky and sun may be many times brighter than a wall, and the picture still shows both, as a camera would.

## Scope
- **HDR scene target** (`RGBA16F`) on `SEMIREALISTIC`; `LOW_POLY` keeps RGBA8. Custom shaders need no change.
- **Exposure:** fixed, or by itself from the picture's mean brightness (small copies of the picture, read a frame
  later), with limits and separate speeds for getting used to light and to dark.
- **Tone mapping:** `NEUTRAL` (default), `FILMIC`, `NONE`. It is the last step before the UI, which is never mapped.
- **Bloom:** `ember.glow` works on HDR values with five sizes instead of one, so only what is bright blooms.
- **Grading by a table:** a 32 x 32 x 32 lookup table as a PNG strip, after the tone mapping.
- **Environment files** get `exposure` and `toneMap`; the editor's environment panel shows them. The page
  `guide/editor/environment.md` is updated.

## Non-goals
Output to HDR screens, lens flares, film grain.

## API sketch
```java
@PublicApi public enum ToneMap { NONE, NEUTRAL, FILMIC }
@PublicApi public final class Exposure {                 // renderer.exposure()
    public boolean automatic;
    public float stops;                                  // added to the result; +1 is twice as bright
    public float min = -4f, max = 4f;
    public float toBright = 3f, toDark = 1f;             // stops a second
    public ToneMap toneMap = ToneMap.NEUTRAL;
    public String table;                                 // texture asset, or null
}
```

## Performance
2560 x 1440 on the reference PC: all of it at most 0.8 ms GPU. Reading the brightness never waits for the GPU.

## Fallback
On `LOW_POLY` `stops` multiplies the light, and tone mapping, table and `automatic` do nothing, with one warning in dev.
Whether phones can have a simple version is measured in F3-167.

## Acceptance criteria
1. A lamp of intensity 20 blooms and keeps its colour; a white wall in the sun does not bloom.
2. From a dark hall into the yard, automatic exposure settles within 2 s and does not swing back and forth.
3. The demos on `LOW_POLY` look exactly as before, pixel by pixel.
4. The UI has the same colours with every tone map.
5. Exposure and tone map can be set in the editor and are undone, saved and played.

## Tests
`ExposureTest` (2, with given brightness), picture tests (1, 3, 4), the editor check part `environment` (5).

## Risks and questions
- Effects written by games expect 0 to 1. **Proposed default:** they run after the tone mapping unless their file says
  `"hdr": true`.

## Implementation notes (2026-12-23)
**Built:** `Exposure`, `ToneMap`, `renderer.exposure()`; `RGBA16F` scene target on `SEMIREALISTIC` (RGBA8 with a warning
if a driver refuses it); the internal effect `ember.tone` (`tone.frag`: exposure, tone map, table in one pass);
bloom in five sizes; `exposure` and `toneMap` in environment files, blended like everything else there; the parts
**Exposure** and **tone map** in the editor's panel (its old part "Exposure and colours" is now "Colours").

**How it works**
- The scene target keeps screen colours (gamma 2.2) and only lets them go above 1. So the games' own shaders and all
  blending stay as they are. Effects for light decode with `ember_toLight` (`ember/exposure.glsl`).
- Order on `SEMIREALISTIC`: effects with `"hdr": true` (`ember.glow` has it), tone map, the other effects, grading. The
  tone map always runs, so there the world is always drawn into the scene target.
- Fog is mixed as light on `SEMIREALISTIC`, not as screen colours, and the sky behind it is not cut off at 1.
- Automatic exposure measures 32 x 32 fields and adapts one pixel, all on the graphics card. Nothing is read back.
- Bloom starts at twice `threshold`, after the exposure: with the standard 0.75 at 1.5, above a white wall in the sun.
- On `LOW_POLY` the stops multiply sun, ambient light, sky, fog and the level's lights. Emission stays.

**Deviations**
1. The brightness is not read into Java a frame later but used on the graphics card. So `ExposureTest` tests files,
   blends, order and `LOW_POLY`, and criterion 2 is checked with real pictures by `runHdrChecks`.
2. Added: `EnvironmentValues.stops`, `Exposure.reset()`, the tasks `runHdrChecks` and `runPictures -Ptier=...`.
3. The table's PNG is read by its pixels, so its texture filter does not matter. Another size than 1024 x 32 is left out
   with a message.

**Checked** (`gradlew :demos:demo-shaders:desktop:runHdrChecks`, all passed)
| Criterion | Result |
|---|---|
| 1 | Beside a lamp of strength 20 the sky goes from (130, 176, 219) to (246, 204, 205); its middle is (255, 240, 233), nearly white with an orange shine. The white wall adds 0 of 255 around it |
| 2 | From the hall into the yard: settled after 1.62 s, no step back |
| 3 | The nine pictures of `demo-shaders` are the same files, byte by byte, as before the change |
| 4 | The UI has the same colour with every tone map, a table and a stop less |
| 5 | Editor check part `environment`: set, undone, done again, saved, played (`demo-physics`, which is `LOW_POLY`: the tone map is checked in the file, not in the picture) |

**Time** (RTX 4070, 2560 x 1440, 3 x 300 frames): the whole frame of a nearly empty yard takes 0.43 ms with
automatic exposure and bloom, 0.29 ms with the tone map alone. Budget: 0.8 ms.

**Open**
- What was just white (255) is 239 with `NEUTRAL`, as its curve keeps room for brighter light.
- `demo-ground` and `demo-navmesh` run on `SEMIREALISTIC` and so look a little different; nobody has judged them yet.
- Only criterion 3's demo was compared by pictures; the other demos share its shaders.
- Not measured on the small Radeon.
- Full suite: 3,335 tests, 2 failed under load, `GroundTeamsTest` (waits 3 s) and `HouseTest` (0.5 s limit); both passed
  when run alone. Eight Android builds, all editor checks and the two 5,000-object speed checks passed.
