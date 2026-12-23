# F3-166 — Fog that catches the light, and a night sky

- Status: Ready for review; written 2026-12-23, not reviewed by the developer yet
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
