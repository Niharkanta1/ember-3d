# F3-083 — Render scale by quality tier

- Status: Implemented 2026-12-19 (I3-875); approved by the developer 2026-12-18 with the rest of Phase 5b's specs (F3-076 to F3-094), every
  proposal as written
- Phase: 5b
- Module / package: `ember-core` (`ember.render`, `render.internal`, the shader `ember.ground`)
- Depends on: F3-052 (render scale, phone budgets), F3-073 (shadows), F3-078 (ground); spike S3-11
- Tasks: I3-875

## Goal
The phone's frame budget is spent by the screen, not by draw calls: bare generated ground took 18.5 ms at full
resolution against 16.7 ms for an empty frame (S3-11), so grass and trees have no room. **Measure first**, then give
the engine **graphics levels** that set the render scale and the other costly settings together, with a default per
device, and **a cheaper shader for the ground**.

## Scope
- **Measure first** (the task's first step, written into this spec's notes before the rest is built): on the phone,
  release build, three rounds, S3-11's views (ground only; ground, props, grass, trees, water) at render scales 1,
  0.85, 0.75, 0.7, 0.6, 0.5, with and without shadows, and with the ground drawn by `ember.toon` and by the new
  `ember.ground`. The numbers set the presets below; the proposed values are a guess until then.
- **Graphics levels** (`ember.render`): `GraphicsLevel` `LOW`, `MEDIUM`, `HIGH`, each a set of values a game may
  change:

  | | LOW | MEDIUM | HIGH |
  |---|---|---|---|
  | Render scale | 0.6 | 0.75 | 1.0 |
  | Shadow map | 1024 | 2048 | 2048 |
  | Shadow distance | 25 m | 40 m | 60 m |
  | Grass density / fade end | 0.35 / 14 m | 0.5 / 18 m | 1.0 / 35 m |
  | Grass kinds | short only | short and tall | all |
  | Instanced shadows (trees) | no | no | yes |
  | See-through smooth | no | no | yes |
  | Ragdolls at once | 3 | 3 | 6 |
  | Areas drawn around the player | 3 | 5 | 9 |

  - **Default by device:** phones and tablets start at `MEDIUM`, desktop at `HIGH`; the engine picks it from the
    platform at start (`EngineConfig.graphicsLevel`, which a game may set or leave to the device).
  - `Renderer.setGraphicsLevel(level)` applies render scale, shadows and the see-through rule at once while playing;
    other systems (grass, ragdolls, streaming) read `Renderer.graphics()` when they build or spawn.
  - A game's **Resolution** setting (F3-052) stays: it overrides the level's render scale.
- **The ground shader `ember.ground`:** for vertex-coloured ground: toon bands from the vertex colour, the sun and the
  shadow map sampled once (no PCF on `LOW`), fog; no textures, no specular, no rim, no outline. Ground meshes from
  F3-078 use it.
- **Upscaling:** the scaled world is drawn up with linear filtering (today's); a sharpening pass is not part of this
  task (risk 2).

## Non-goals
- Automatic level changes from the measured frame rate (a later option).
- Level of detail for models; merging far props (S3-10 consequence 6, decided in I3-980 if needed).

## User-facing behaviour
The game runs at 60 fps on the phone at its default level with grass and trees; a player may pick Low, Medium or High
in the game's settings, and the change shows at once.

## API sketch
```java
// ember.render
@PublicApi public enum GraphicsLevel { LOW, MEDIUM, HIGH }

@PublicApi public final class GraphicsSettings {     // the values of a level; a game may change them
    public float renderScale; public int shadowMapSize; public float shadowDistance;
    public float grassDensity; public float grassFadeEnd; public int grassKinds;
    public boolean instancedShadows; public boolean smoothSeeThrough; public int ragdolls; public int areasDrawn;
    public static GraphicsSettings of(GraphicsLevel level);
}

@PublicApi public interface Renderer {
    GraphicsLevel graphicsLevel();
    /** Applies a level's settings from the next frame on (render scale, shadows, see-through). */
    void setGraphicsLevel(GraphicsLevel level);
    /** The settings in force; read by systems that build or spawn by level. Do not change it while drawing. */
    GraphicsSettings graphics();
}

// ember.app
public final class EngineConfig {
    /** Null: chosen by the device (MEDIUM on phones and tablets, HIGH on desktop). */
    public GraphicsLevel graphicsLevel;
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** nothing to call; the device's default applies. A settings menu calls `setGraphicsLevel`.
- **Names:** "graphics level" (Low, Medium, High), the words players know; not "quality tier", which in Ember3D means
  the art style (`QualityTier`, ADR3-004).
- **Units and conventions:** metres; render scale as a share 0.25–1.
- **Per-frame calls:** none; `graphics()` is read when building or spawning.
- **Cost:** `setGraphicsLevel` may recreate the shadow map (named in its Javadoc); constant otherwise.
- **Internal state:** `graphics()` returns the live settings; changing a field takes effect for things built later,
  and for the render scale and shadows only through `setGraphicsLevel` or `setRenderScale` (documented).
- **Misuse:** a game that sets `renderScale` in `GraphicsSettings` and expects it at once → documented; values out of
  range are clamped with a dev-mode warning naming the field.

## Data model
None saved by the engine; games save the chosen level with their settings.

## Dependencies
`ember-core` only.

## Lifecycle/resource ownership
The shadow map is recreated on a change of its size; the old one is disposed in the same frame.

## Error handling
As in the API review.

## Performance considerations
**Budget at `MEDIUM` on the phone (release):** S3-11's "everything" view (ground, 300 props, grass, trees, water) at
a median frame of at most 16.7 ms, three rounds. The measured table is written into this spec before the presets are
fixed; if `MEDIUM` cannot reach 60 fps, the developer decides between a lower scale and fewer things drawn.

## Worked example
A settings menu:
```java
renderer.setGraphicsLevel(GraphicsLevel.valueOf(settings.graphics));   // "LOW", "MEDIUM", "HIGH"
```

## Acceptance criteria
1. The measurement table is in the notes, three rounds on the phone, before the presets are set.
2. The phone at `MEDIUM`: S3-11's everything view at 60 fps (median ≤ 16.7 ms), three rounds.
3. `setGraphicsLevel` changes render scale, shadows and the see-through rule within a frame; nothing leaks (shadow
   maps disposed, counted).
4. The device default is `MEDIUM` on Android and `HIGH` on desktop; `EngineConfig.graphicsLevel` overrides it.
5. `ember.ground` draws the generated ground with the cartoon look; a picture beside `ember.toon` shows no difference a
   player would notice from above.

## Tests
`GraphicsSettingsTest` (presets, clamping), `GraphicsLevelTest` (headless renderer applies the level; shadow map
recreated once), shader compile test for `ember.ground`; the phone table in `demo-ground`.

## Risks/open questions
1. **Names:** the plan said "quality tier"; `QualityTier` already names the art style, so the spec proposes
   "graphics level". The developer confirms.
2. **Blurry text in the world** at 0.6–0.75 (the UI is drawn at full size and stays sharp). A sharpening pass would
   be its own task if the pictures need it.
3. If even `LOW` misses 60 fps with grass, the phone's default drops tall grass entirely and the finding is written
   here.

## Implementation notes (I3-875, 2026-12-19)
**Measured first** (acceptance 1; RMX3461, release build, GPU time from timer queries, the median of 40 frames in each of
three interleaved rounds; temporary harness, removed). `demo-ground`, seed 42, 12 areas, with the grass of the old
phone setting; the ground by `ember.toon` and by `ember.ground`; shadow map 1024 over 30 m unless named. Milliseconds,
rounds 1 / 2 / 3:

| View | Render scale | Toon, shadows | Ground, shadows | Toon, none | Ground, none |
|---|---|---|---|---|---|
| Ground only | 1 | 14.4 / 14.4 / 14.4 | 3.9 / 3.9 / 3.9 | 12.7 / 12.7 / 12.7 | 2.4 / 2.4 / 2.4 |
| Ground only | 0.85 | 10.8 / 10.8 / 10.8 | 3.0 / 3.0 / 3.0 | 11.6 / 11.5 / 11.5 | 1.8 / 1.8 / 1.7 |
| Ground only | 0.75 | 8.9 / 10.6 / 10.6 | 2.6 / 2.6 / 2.5 | 9.3 / 9.3 / 9.3 | 1.5 / 1.5 / 1.5 |
| Ground only | 0.7 | 9.5 / 9.5 / 9.5 | 2.4 / 2.4 / 2.4 | 8.3 / 11.7 / 8.3 | 1.4 / 1.4 / 1.4 |
| Ground only | 0.6 | 7.7 / 7.6 / 7.6 | 2.1 / 2.1 / 2.0 | 9.0 / 9.0 / 9.0 | 1.1 / 1.1 / 1.1 |
| Ground only | 0.5 | 7.9 / 7.9 / 7.9 | 1.8 / 1.8 / 1.8 | 6.6 / 6.6 / 6.6 | 0.9 / 0.9 / 0.9 |
| Ground only | 0.75, shadow map 2048 over 40 m | 9.3 / 9.4 / 9.4 | 3.5 / 3.5 / 3.6 | | |
| Ground only | 0.6, shadow map 1024 over 25 m | 10.4 / 7.6 / 7.6 | 2.1 / 2.1 / 2.0 | | |
| Pond, everything | 1 | 15.9 / 15.9 / 15.9 | 7.2 / 7.3 / 7.3 | 14.1 / 14.1 / 14.1 | 5.8 / 5.8 / 5.8 |
| Pond, everything | 0.85 | 11.9 / 11.9 / 11.9 | 5.4 / 5.5 / 5.6 | 10.5 / 10.5 / 10.5 | 4.2 / 4.2 / 4.2 |
| Pond, everything | 0.75 | 9.7 / 9.7 / 9.7 | 4.6 / 4.6 / 4.7 | 10.3 / 10.3 / 10.3 | 3.5 / 3.5 / 3.5 |
| Pond, everything | 0.7 | 8.7 / 8.7 / 8.7 | 4.2 / 4.2 / 4.3 | 9.2 / 9.1 / 9.1 | 3.1 / 3.1 / 3.1 |
| Pond, everything | 0.6 | 8.5 / 8.4 / 8.4 | 3.5 / 3.5 / 3.6 | 10.0 / 10.0 / 10.1 | 2.5 / 2.5 / 2.5 |
| Pond, everything | 0.5 | 8.7 / 8.8 / 8.9 | 2.8 / 2.8 / 2.9 | 7.5 / 7.4 / 7.4 | 2.0 / 2.0 / 2.0 |
| Pond, everything | 0.75, shadow map 2048 over 40 m | 10.1 / 10.1 / 10.1 | 5.5 / 5.5 / 5.5 | | |
| Pond, everything | 0.6, shadow map 1024 over 25 m | 8.5 / 8.5 / 8.5 | 3.5 / 3.5 / 3.6 | | |
| Trees and props, everything | 1 | 15.2 / 15.2 / 15.2 | 8.8 / 8.8 / 8.8 | 13.6 / 13.6 / 13.6 | 7.7 / 7.7 / 7.7 |
| Trees and props, everything | 0.85 | 11.3 / 11.3 / 11.3 | 6.7 / 6.6 / 6.6 | 10.0 / 10.1 / 10.1 | 5.6 / 5.6 / 5.6 |
| Trees and props, everything | 0.75 | 9.3 / 9.3 / 9.3 | 5.5 / 5.5 / 5.5 | 9.9 / 9.9 / 9.9 | 4.7 / 4.7 / 4.7 |
| Trees and props, everything | 0.7 | 10.0 / 10.0 / 10.0 | 5.0 / 5.0 / 5.0 | 8.8 / 8.8 / 8.8 | 4.2 / 4.2 / 4.2 |
| Trees and props, everything | 0.6 | 7.9 / 7.9 / 7.9 | 4.0 / 4.0 / 4.0 | 9.6 / 9.6 / 9.6 | 3.3 / 3.3 / 3.3 |
| Trees and props, everything | 0.5 | 8.5 / 8.4 / 8.4 | 3.2 / 3.2 / 3.2 | 7.2 / 7.2 / 7.2 | 2.6 / 2.6 / 2.6 |
| Trees and props, everything | 0.75, shadow map 2048 over 40 m | 9.7 / 9.7 / 9.7 | 4.7 / 6.3 / 4.7 | | |
| Trees and props, everything | 0.6, shadow map 1024 over 25 m | 7.9 / 8.0 / 8.0 | 4.0 / 4.0 / 4.0 | | |

- **The ground shader is the larger win:** 15.9 → 7.3 ms at full resolution with everything, 14.4 → 3.9 ms for the bare
  ground. Render scale 0.75 takes it to 4.7 and 2.6 ms.
- Some rows with less work show more time (`ember.toon` at 0.75 without shadows). The phone most likely lowers its GPU
  clock when there is little to do; the clock was not read. Compare such rows with care: what counts is whether a frame
  stays under 16.7 ms.
- Frames were 16.3–17.0 ms in every row but the two full views by `ember.toon` at full scale with shadows (17.3–18.1 ms).

**Presets:** the proposed ones, unchanged. They leave room for what Phase 5b still adds.

**The levels on the phone** (acceptance 2; the final code, the world made again at each level, 300 frames each, three
interleaved rounds):

| Level | View | Frame, rounds 1 / 2 / 3 | Over 20 ms, of 300 | GPU, rounds 1 / 2 / 3 | Areas |
|---|---|---|---|---|---|
| LOW | pond | 16.6 / 16.6 / 16.5 ms | 5 / 5 / 1 | 3.6 / 4.8 / 4.8 ms | 6 |
| LOW | trees | 16.7 / 16.7 / 16.6 ms | 4 / 3 / 4 | 3.9 / 5.1 / 5.1 ms | 6 |
| MEDIUM | pond | 16.7 / 16.6 / 16.6 ms | 1 / 2 / 4 | 5.9 / 10.4 / 10.4 ms | 7 |
| MEDIUM | trees | 16.7 / 16.6 / 16.6 ms | 3 / 3 / 4 | 6.8 / 10.0 / 11.3 ms | 7 |
| HIGH | pond | 16.6 / 16.6 / 16.5 ms | 6 / 7 / 5 | 12.5 / 12.5 / 12.5 ms | 9 |
| HIGH | trees | 16.6 / 16.6 / 16.6 ms | 6 / 1 / 1 | 11.6 / 12.7 / 12.6 ms | 10 |

**Built**
- `GraphicsLevel`, `GraphicsSettings` (`of`, `reset`, `clamp`), `Renderer.graphicsLevel`, `setGraphicsLevel`, `graphics`,
  `EngineConfig.graphicsLevel`. The renderer keeps one `GraphicsSettings` for each level, so a game's changes stay with
  their level; setting the same level again applies them.
- `setRenderScale` after `setGraphicsLevel` wins until the level is set again; the shooter and the platformer demos set
  their Resolution that way and needed no change.
- `Lighting.shadowDistance` and `shadowMapSize` are 0 by default, which means the level's.
- `ember.ground`: the first directional light and one shadow sample; other lights do not light it. `demo-ground` uses it.
- `demo-ground`: key L and button "Level" go through the levels and make the world again around the player; this replaces
  `CoverQuality`.

**Checked**
- `GraphicsSettingsTest` 3, `GraphicsLevelTest` 4 (the shadow map made once for a new size, every old one disposed),
  `GraphicsLevelDefaultTest` 1, `GroundShaderTest` 2. Full build: 1901 JVM tests, 1896 passed and 5 skipped.
- Acceptance 5: the phone's pictures of both shaders differ by 0.4 of 255 on average on path and grass, and by nothing on a
  cliff.

**Deviations**
- The phone's "everything" view had about 150 props at `MEDIUM`, not S3-11's 300. S3-11 measured 0.2 ms for 300.
- `EngineConfig.instancedShadows` (F3-080) is gone: the level chooses it.
- `SeeThroughWindow.Style.SMOOTH` follows the level only, no longer the quality tier.
- `ember.ground` takes one shadow sample at every level, not only on `LOW`.
- `areasDrawn` is a target: `demo-ground` turns it into a distance, and got 6, 7 and 9–10 areas for 3, 5 and 9.
- `ragdolls` has no reader until ragdolls are built (I3-890).

**On the phone in a whole game** (F3-094, 2026-12-25, Tumble Valley at 60 pictures a second): `LOW` with 96 moving bodies,
3 ragdolls and 24 enemies, `MEDIUM` with 85, 3 and 24, `HIGH` with 165, 6 and 24. What the runs reached, not the most.

**Open**
- Games that leave the shadow settings alone now get the level's: 2048 over 40 m on phones instead of 1024 over 30 m
  (0.4–0.9 ms of GPU time more in the pond view), and 60 m on desktops instead of 30 m, with edges half as fine. The shooter
  and the platformer demos were not measured again.
- **Saw-toothed stripes on leaves** where a face is nearly edge-on to the sun, from trees' own shadows (`HIGH`). They were
  there with the 30 m map and are coarser at 60 m. Not fixed here.
