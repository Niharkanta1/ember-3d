# F3-073 — Fog and shadows

- Status: Implemented 2026-12-17 (I3-794); softness 1 is slightly over its phone budget
- Phase: 5
- Module / package: `ember-core` (`ember.render`), `kit-physics`, `kit-gameplay` (`kit.character`)
- Depends on: F3-072, F3-013, F3-064 (what is below a character)
- Tasks: I3-794

## Goal
Mist lies in valleys, far hills fade into the sky, shadows have soft edges when a game wants them, and a round shadow
below a jumping character shows where it will land.

## Scope
- **Low fog:** thicker below a height, thin above it.
- **Fog in the sky's colour:** far things take the colour of the sky behind them, with a glow around the sun.
- **Soft shadow edges:** a setting with three steps.
- **Shadow distance per environment,** and shadows that fade out at their edge instead of ending in a line.
- **`GroundShadow`:** a round dark spot on the ground below a character.

## Non-goals
- Light shafts and fog that is lit or moves (volumes); F3-074's light cones are separate.
- Several shadow maps for near and far (cascades), shadows from point and spot lights (Phase 10).
- Edges that get softer with distance from the thing that casts them.

## User-facing behaviour
```json
"fog":     { "color": "sky", "start": 25, "end": 90,
             "low": { "top": 1.5, "bottom": -2, "amount": 0.8, "color": "#dfe8ee" } },
"shadows": { "softness": 2, "distance": 35, "strength": 0.9 }
```
```java
world().add(hero, new GroundShadow());        // with CharacterController its place is found by itself
```
| `softness` | Samples a pixel | For |
|---|---|---|
| 0 | 4 (as today) | the default; pixel art |
| 1 | 9 | soft edges on the phone |
| 2 | 16, turned by a pattern | desktop |

## API sketch
```java
@PublicApi public final class Lighting {
    public float fogLowTop, fogLowBottom = -1f, fogLowAmount;   // metres; amount 0 (default): no low fog
    public final Color fogLowColor = new Color(0, 0, 0, 0);     // alpha 0: the fog's colour
    public boolean fogSky;                                      // take the sky's colour; needs a sky
    public int shadowSoftness;                                  // 0 to 2
    public float shadowStrength = 1f;                           // 0: no shadow, 1: no sunlight in it
}
/** A round shadow on the ground below an entity. */
@PublicApi public final class GroundShadow {
    public float radius = 0.45f;
    public float strength = 0.55f;
    /** Metres above the ground at which it has vanished; it grows softer and wider on the way. */
    public float maxHeight = 6f;
    /** Where the ground is: written by the kit, or by the game. */
    public final Vector3 point = new Vector3();
    public final Vector3 normal = new Vector3(0, 1, 0);
    public boolean onGround;                                    // false: nothing is drawn
}
// kit.character: fills GroundShadow for entities with a CharacterController through CharacterBackend.cast
@PublicApi public final class GroundShadowSystem extends EntitySystem { }
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** words in the environment file; one component for the round shadow.
- **Names:** "low fog" says what it looks like, better than "height fog" for who writes the file.
- **Units and conventions:** heights in metres in the world; strengths from 0 to 1.
- **Per-frame calls:** none new.
- **Cost:** turning low fog, sky fog or softness on or off compiles shader variants once, as `fog` does today.
- **Internal state:** none handed out.
- **Misuse:** `fogSky` without a sky uses `fogColor` and says so once. Other values are checked by `Lighting.problem()`.

## How it works
- **Low fog** adds up the thickness along the line from the eye to the point, for a fog that is full at `bottom` and
  gone at `top`. This has a formula, so it costs a few operations and stays right when the camera itself is in the mist.
- **In the sky's colour:** the fog chunk calls the sky's colour function (F3-072) for the pixel's direction. With a
  picture for a sky a small blurred copy made at loading is read.
- **Custom shaders** that call `ember_applyFog` get all of it without a change. The fog then also covers decals,
  particles and instanced models where it does today.
- **Soft edges:** more samples in a wider circle of the same shadow map. At softness 2 the circle is turned by a fixed
  pattern of 4 × 4 pixels.
- **Fading out:** over the last tenth of `shadowDistance` the shadow goes to light.
- **The round shadow** is a flat quad, turned to the ground's normal, drawn with the decals and darkening what is below.
  It is moved from the last step's place to this one's, as transforms are, so it does not shake. It is drawn only where
  the ground is found, so over a pit there is none, which is the point of it.
- **Beside the sun's shadow** it would double the darkness when standing; it fades in with the height above the ground
  when the entity's model casts a shadow.

## Data model
The parts `fog.low`, `fog.color: "sky"` and `shadows` in environment files; component `GroundShadow` in the core.

## Dependencies
No new libraries.

## Lifecycle/resource ownership
The renderer owns the quad and its picture. A `GroundShadow` is plain data.

## Error handling
`bottom` not below `top`, amounts outside 0 to 1, a softness that is not 0, 1 or 2: in files with the file's problems,
in `Lighting` as F3-013 does (an error in dev runs, clamped and logged in a release).

## Performance considerations
On the phone at 1600 × 900: low fog at most 0.3 ms of GPU time, softness 1 at most 0.6 ms more than 0, 20 round shadows
at most 0.2 ms with their rays. With all of it off, the same shader source as before is compiled.

## Worked example
The yard of `demo-physics` with mist in its hollows; the viewer's dusk with fog in the sky's colour; the platformer
demos.

## Acceptance criteria
1. Games that set none of it draw the same pictures as before, pixel by pixel.
2. Low fog: full below `bottom`, none above `top` for a level view, no edge where the camera enters it.
3. Far hills against a gradient sky differ from the sky behind them by at most 2 of 255 steps beyond `end`.
4. Softness 1 and 2 give edges of about 2 and 4 map pixels, without stripes on lit ground, in PBR; toon keeps its
   stepped edge.
5. No line is seen where the shadows end.
6. The round shadow lies on slopes, steps and moving platforms, vanishes over a pit and at `maxHeight`, and is where the
   character lands from a straight fall within 2 cm.
7. Environment blends (F3-072) include all of it.
8. Works on desktop and phone, and the budgets hold. `gradlew build` passes.

## Tests
Formula tests for low fog in Java beside the shader's (2), `LightingTest` for the checks, `EnvironmentFileTest` grows,
`GroundShadowTest` in `kit-physics` (6); picture comparison by script (1, 3, 4, 5). By hand: 8.

## Risks/open questions
1. **Toon shading** keeps its hard shadow edge, as that is its look. **Proposed: yes.**
2. **The round shadow as a quad** can stick out over an edge it stands on. **Proposed:** it is cut where the depth below
   differs on desktop and phones that can read it, otherwise it is made smaller near an edge.
3. **More samples on the phone:** F3-052 found that the phone's GPU is limited by its pixels. The default stays at 0,
   and the demos use 1 only if 60 FPS hold.

## Notes for the implementer (2026-12-17)
Read "Handing over" under Phase 5 in `IMPLEMENTATION_PLAN.md` first.

**Do not start before** I3-792 is done: the sky's colour function and the environment files come from there.

**Where things are**
- `fog.glsl` (`ember_applyFog`), `shadows.glsl`, `toon.glsl`; the shadow's place and size in `SceneLights.placeShadow`.
- `DecalDraw` for how flat quads on the ground are drawn; `scene_depth.glsl` and the feature `sceneDepth` (F3-016) for
  reading the depth, with its fallback where a GPU cannot.
- `CharacterBackend.cast` with radius 0 is the ray. F3-064's notes say where a character's feet are.

**Settled here**
- **`GroundShadowSystem`** runs in `FIXED` after `CharacterControllerSystem`, so `point` belongs to the same step as
  the character's place. The core keeps the last step's place for drawing between two steps.
- **What counts as ground:** static and kinematic bodies and loose ones alike, with the character's own mask; a zone
  (trigger) does not. One-way bodies (F3-065) count when they are below the feet.
- **The ray starts** a little above the feet and is `maxHeight` long. While the character stands, `c.groundNormal` and
  the feet are used without a ray.
- **`kit.character` may use `ember.render`;** the component is in the core, so a game without the kit can fill it.
- **Softness 0 is today's shader,** source and all (criterion 1; until 2026-12-19, see F3-013's notes). The other
  steps are variants of their own.
- **`shadows.distance`** in a file is `Lighting.shadowDistance`. `SceneLights` sizes the map by it, so a blend between
  two distances moves the edges of shadows; change it at the start of the blend if that can be seen.

**Tests:** `GroundShadowTest` can use `Ground` and `CharacterMoves` of `kit-physics`. The pictures for criterion 1 are
taken before the first change, as in F3-072.

## Implementation notes (I3-794, 2026-12-17)
**What is where**
- `ember.render`: the new fields of `Lighting` and `EnvironmentValues` (also `fogSky` and `shadowStrength`),
  `GroundShadow`. In `internal`: `ExtrasAttribute` (which of it is on, as bits of one shader variant, and the values),
  `SkyBlurs` (the blurred copies, 64 x 32), `GroundShadowDraw` (all round shadows in one draw call).
- `fog.glsl`, `shadows.glsl` (`EMBER_SHADOW_SOFTNESS`, `EMBER_SHADOW_FADE`).
- `kit.character`: `GroundShadowSystem`, `CharacterBackend.mask`; `Physics.capsuleMask`.
- Demos: mist, sky-coloured fog and softness 1 in the yard of `demo-physics`; the dummy in "Works" has a round shadow.

**Decided on the way**
- **What an amount means:** low fog of `amount` 0.8 hides 80 % of a thing behind 10 metres of full fog.
- Low fog works without distance fog. Distance fog is put over it, so that far things end in the sky's colour.
- **Softness 1** weighs its nine samples by how much of a square of 2 x 2 map pixels they cover, which gives a smooth
  edge without a pattern. Wider samples compare with the surface's plane, not with one depth, so lit ground has no
  stripes. Toon uses the same at softness 2 and cuts it at one half: hard, without the jagged steps of softness 0.
- **The fade at the map's edge** and `strength` come with softness above 0, a strength below 1 or a `shadows` part in
  the file. A game that sets none of them keeps the old source and its pictures.
- `softness` and `distance` change at the start of a blend; only the strength is blended.
- `GroundShadow` gets its place through `place(point, normal)`, which keeps the step before for drawing.
- On flat ground a standing character needs no ray; on a slope it does, because the lowest point of a capsule is not
  on the slope. Edges are looked for in every fourth step.

**Checked**
1. By script: the 16 pictures of six games are the same but for the time readout. 2. `GroundFogTest`.
3. By script: the whole picture at the fog's end differs from the sky alone by at most 2 of 255. 4 and 5. By pictures in
`ember.pbr` and toon, also with a map of 14 metres, whose edge was in view. 6. `GroundShadowTest` and pictures of a jump.
7. `EnvironmentBlendTest`. 8. `gradlew build` passes and the desktop was looked at; the phone was measured with
I3-796 (below); **open:** whether the yard itself holds 60 FPS with softness 1 there.

**Deviations**
- Risk 2 proposed to cut the round shadow by the depth picture where a GPU can read it. It is made smaller near an edge
  everywhere instead: reading the depth costs a copy of the whole picture each frame for one small spot.
- The example in the spec shows the viewer's dusk; it has had fog in the sky's colour since the file says so.

**Phone** (release, with I3-796, 2026-12-17, the viewer's room at about 1600 x 900, the same numbers twice): low fog
0.2 ms (budget 0.3), softness 1 0.7 ms (budget 0.6, **slightly missed**), softness 2 0.7 ms, 20 round shadows under
0.05 ms without their rays (budget 0.2 with them).
