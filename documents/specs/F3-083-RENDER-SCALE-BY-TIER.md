# F3-083 — Render scale by quality tier

- Status: Draft at template depth 2026-12-18, written with the rest of Phase 5b's specs (F3-076 to F3-094) for one
  review by the developer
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
