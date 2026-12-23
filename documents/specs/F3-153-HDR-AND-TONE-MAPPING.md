# F3-153 — Light brighter than white: HDR, exposure and tone mapping

- Status: Ready; approved by the developer 2026-12-23 with the proposed defaults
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
