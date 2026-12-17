# F3-072 — Sky and environment files

- Status: Implemented 2026-12-17 (I3-792); the phone after the background (criterion 8) is open
- Phase: 5
- Module / package: `ember-core` (`ember.render`, `ember.assets`, `ember.scene3d`), `ember-devtools`
- Depends on: F3-013 (lights, shadows, fog), F3-011 (shaders), F3-014 (post effects), F3-057 (maps)
- Tasks: I3-792

## Goal
A level has a sky and a mood: sky, sun, ambient light, fog and colour grading are in one file that a level names, can be
changed while the game runs, and blend from day to dusk or from outside to a cave.

## Scope
- **A sky** behind the world: a gradient of three colours with a sun disc, or a picture.
- **Ambient light from above and below:** a colour for the sky's side of things and one for the ground's.
- **Environment files,** `*.env.json`, with everything above, the sun and colour grading. Hot reload.
- **`Environments`,** from `renderer.environment()`: shows one, with a smooth change.
- **Levels and maps name theirs.**
- **The Lighting panel** of the dev tools shows and changes the running environment and can copy it as JSON.

## Non-goals
- A clock for the time of day. Games call `show` when they want; a later task may build a day from several files.
- Image-based lighting and reflections of the sky (Phase 10). Clouds that move; stars; a moon.
- Fog in low places and the round shadow (F3-073); rain and wind (F3-074). They add their own parts to the file.
- Several environments at once in different parts of the picture.

## User-facing behaviour
```json
{ "version": 1,
  "sky":     { "top": "#3d7cc9", "horizon": "#cfe4f2", "ground": "#6b6157", "sunSize": 2.5, "sunGlow": 0.6 },
  "sun":     { "yaw": 35, "pitch": 50, "color": "#fff1d8", "intensity": 3.2 },
  "ambient": { "sky": "#bcd6f0", "ground": "#8a7a66", "intensity": 0.5 },
  "fog":     { "color": "sky", "start": 25, "end": 90 },
  "grade":   { "exposure": 1.0, "contrast": 1.05, "saturation": 1.1, "tint": "#ffffff" } }
```
```java
renderer.environment().show("env.day");            // at once
renderer.environment().show("env.dusk", 4f);       // over four seconds
```
- **A picture** instead of the gradient: `"sky": { "picture": "texture.sky_hills", "turn": 90 }`, twice as wide as high,
  all around and from top to bottom.
- **In a map:** `"environment": "env.day"` beside `"base"`. **In Blender:** the property `environment` on any node of
  the level, best on an empty of its own.
- **Parts that are missing** in a file take the values of `Lighting` as they are today. A game without environment files
  looks exactly as before.

## API sketch
```java
// Happy path, in a scene's enter()
Level level = new LevelLoader(assets, prefabs).load(world(), "map.yard");
context.renderer().environment().show(level.environment());

@PublicApi public interface Environments {
    void show(String id);                      // asset ID, type "environment"; null: none, as before this task
    void show(String id, float seconds);       // blends from what is shown now, also in the middle of a blend
    String current();                          // the one shown or blended to; null without
    float progress();                          // 1 when no blend is running
    /** Values the game sets on top, each frame it wants to: lightning, a flash. */
    EnvironmentValues values();
}
/** What is drawn now, after blending. Colours are linear. Writing here lasts until the next frame. */
@PublicApi public final class EnvironmentValues {
    public final Color skyTop, skyHorizon, skyGround, sunColor, ambientSky, ambientGround, fogColor, tint;
    public final Vector3 sunDirection;
    public float sunIntensity, sunSize, sunGlow, ambientIntensity, fogStart, fogEnd, exposure, contrast, saturation;
}
public final class Level { public String environment(); }      // null when the level names none
public interface Renderer { Environments environment(); }
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** one file and one call.
- **Names:** environment and sky as elsewhere; `show` because only one is shown.
- **Units and conventions:** the sun's `yaw` and `pitch` are where it stands, in degrees, pitch above the horizon.
  Colours in files are written as on the screen and turned into linear ones, as in other files.
- **Per-frame calls:** `values` hands out one object that is reused.
- **Cost:** `show` compiles nothing new after the first time: whether a sky, fog and grading exist are the only
  switches, and a blend turns on what either side needs.
- **Internal state:** `values` is made for writing and is filled anew each frame.
- **Misuse:** an unknown ID names those there are.

## How it works
- **The sky** is one triangle over the whole picture at the far end of the depth range, drawn after solid things and
  before decals and transparent ones, so it costs only the pixels that show it. The view direction of each pixel gives
  the colour.
- **Clear colour:** used only without a sky, as today.
- **Ambient light:** `mix(ground, sky, normal.y * 0.5 + 0.5)` in place of one colour, in the PBR, toon and custom shader
  chunks. Two equal colours give today's value.
- **The sun** of a file drives an entity-free light in the place of the default sun. `DirectionalLight`s in the level
  are added as before, and the first with a shadow keeps it.
- **`"color": "sky"`** for the fog takes the horizon's colour in each direction (F3-073 makes it exact for low sun).
- **Grading** uses `ember.grade` at the end of the chain, added by the environment when a file has the part. A `grade`
  the game added itself stays and is applied as well.
- **Blending** mixes every number and colour; directions turn along the shorter way. Between a gradient and a picture
  both skies are mixed in the shader. Between two pictures too, with both loaded.
- **Where values come from:** `Lighting` fields, then the file over them, then what the game writes into `values`.
  `Lighting` itself is not changed, so taking the environment away restores the old picture.

## Data model
- Manifest type `environment` for `*.env.json`, `version` 1, colours as `#rrggbb`, read with all problems at once.
- Map files: the key `environment` (version stays 1, as with `body`). glTF: the property `environment` on one node.
- The asset tool gives such files the ID `env.<name>`; `ManifestTool` needs a line for it.

## Dependencies
No new libraries. `ember.render` reads the files through `ember.assets`.

## Lifecycle/resource ownership
The environment belongs to the renderer, not to a scene, as `Lighting` does: `show(null)` or the next scene's `show`
ends it. Textures of a sky belong to their asset group; unloading one that is shown is logged and the horizon's colour
is used.

## Error handling
- File: unknown keys, colours that cannot be read, `fog.end` not above `start`, sizes below 0, both `picture` and
  colours.
- Level: two nodes or a node and the map naming different environments; an ID that is not in the manifest.
- A picture that is not twice as wide as high: a warning with its size.

## Performance considerations
On the phone at 1600 × 900, `LOW_POLY`: the sky at most 0.4 ms of GPU time when it fills half the picture; everything
else within the measuring error. A blend of two skies may cost twice that. No garbage per frame.

## Worked example
`demo-viewer` gets day, dusk and night files and a key to go round them; `demo-physics`' yard gets the day.

## Acceptance criteria
1. A game without environment files draws the same pictures as before, compared pixel by pixel in `demo-viewer`,
   `demo-arena` and Ember Shooter at fixed moments.
2. The gradient, the disc and the picture are where they should be: sun at `yaw` and `pitch`, shadows falling away from
   it, the picture's middle at `turn`.
3. Walls facing up are lit by the sky's colour and those facing down by the ground's, in PBR, toon and a custom shader.
4. A blend of 4 s has no jump, also when a new one starts in the middle or the game is paused.
5. The sky works with pixelation, glow, vignette, render scale and outlines, and at any window shape.
6. Levels and maps give their environment; the editor shows the map in it and can set it.
7. Changing a file while the game runs shows at once; every problem is reported as described.
8. Works on desktop (OpenGL 3.3) and the phone (OpenGL ES 3.0) and after the app was in the background; the budget
   holds.
9. `gradlew build` passes.

## Tests
`EnvironmentFileTest` (7), `EnvironmentBlendTest` (4), `LevelEnvironmentTest` (6), shader assembly for both platforms,
scene light tests for the ambient pair; picture comparison by script (1, 2, 3, 5). By hand: 8.

## Risks/open questions
1. **Pictures all around in one texture** (equirectangular) instead of six sides of a cube. **Proposed: yes.** Every
   free sky comes in this form and it needs no new loader; straight up and down it is less sharp. 2048 × 1024 on the
   phone.
2. **Grading through the post chain** costs a full-screen pass on the phone. Files for the phone can leave the part out;
   Ember Shooter's measurements (F3-052) showed that full-screen passes are what hurts there.
3. **Free sky pictures** would be a download. The demos use gradients and one small picture made by a script.

## Notes for the implementer (2026-12-17)
Read "Handing over" under Phase 5 in `IMPLEMENTATION_PLAN.md` first.

**Where things are**
- `Lighting` is read once a frame by `SceneLights.update`, which fills the frame's environment and makes the default
  sun. `ModelLights` keeps a copy of that environment for each model (`sync`), so new values must reach it as well.
  `WorldPass` has a second way for views without a scene's frame (`viewLighting`), which the editor uses.
- Ambient light is `u_ambientLight` in `lights.glsl`, `pbr.glsl` (with and without image-based light) and `water.frag`;
  declared in `env.glsl`. Fog is `fog.glsl`. Those two files come from gdx-gltf: note a change in their head and
  `NOTICE`.
- Maps: `MapFile.read` knows `version`, `base` and `objects`; `MapDocument` in `ember-devtools` reads and writes the
  same keys and must keep the new one. Levels: the words in `LevelLoader`. The Lighting panel: `RenderPanels.lighting`.
- `ember.grade` (`grade.shader.json`) has exposure, contrast, saturation and tint already.

**Settled here**
- **Order of work:** take the pictures for criterion 1 first; they cannot be taken afterwards.
- **Colours:** `Lighting` and the light components hold linear values. The reader of environment files turns `#rrggbb`
  into them; `values()` is linear, the `tint` too. The sky goes through the same output step as models, so a colour in
  a file is the colour on the screen when no grading is on.
- **Two suns:** the file's sun takes the place of the default sun, also when the level has `DirectionalLight`s. A level
  with a sun of its own should name a file without `sun`. `LOW_POLY` has 2 slots for such lights. If no light of the
  level casts the shadow, the file's sun does.
- **`demo-viewer`** has a sun in its level. The demo takes that entity's light away while one of the new files is
  shown, and without a file the demo looks as before (criterion 1).
- **Warm-up:** `Materials.warmUp` in a scene's `enter` must see the variants of the environment that is shown, so
  `show` comes before it.
- **Map keys:** version stays 1. A map without the key loads and saves unchanged, byte for byte.
- **The Blender add-on** needs nothing: custom properties come through by themselves. Its checks (`blenderCheck`) must
  accept the name.

## Implementation notes (I3-792, 2026-12-17)
**What is where**
- `ember.render`: `Environments` (`Renderer.environment()`), `EnvironmentValues`. In `internal`: `EnvironmentFile` (read
  and checked), `EnvironmentStage` (what is shown, the blend), `SkyPicture`, `SkyDraw`, `SkyUniforms`,
  `AmbientBelowAttribute`. Shaders: `sky.glsl` (the sky's colour function, for F3-073), `sky.vert`, `sky.frag`.
- `ember.scene3d`: `Level.environment()`; the word `environment` on a level's nodes and in maps. `ManifestTool` makes
  `env.<name>` of `*.env.json`. Dev tools: the part in the Lighting panel, and the map editor's "Change".
- Demos: key E in `demo-viewer` goes round none, day, dusk, night and a picture (`make_sky.py`); the yard of
  `demo-physics` names `env.day` in its map.

**Decided on the way**
- Each value is a place in one array, so a blend is one loop. Every frame the blend starts from what is on the screen,
  also when a new one begins in the middle. It runs on game time and stands still while the game is paused.
- The ground's ambient light is a shader variant of its own (`ambientBelowFlag`), compiled only when sky and ground
  differ. As a plain uniform that was 0 it changed single pixels in every game.
- **The shadow map's turn** came from gdx-gltf's camera, which keeps the turn of the sun before: after a scene with
  another sun, shadow edges were up to one map pixel elsewhere. It is now set from the sun's direction each frame, on
  the same axes the map snaps to.
- An environment outlives the scene. A scene that wants none calls `show(null)`.
- The sun's disc is added to the glow instead of replacing it; at dusk it was darker than the sky around it.

**Checked**
1. By script: 16 pictures of six games at fixed frames; the only differences are the viewer's new button and the
   time readout in `demo-physics`. The script needs sequential hash codes (`-XX:hashCode=3`) and a render sorter that
   does not order by identity hash, as the draw order of equal things otherwise changes between builds.
2. By pictures: the disc is in the middle when looking along yaw and pitch, the picture's middle at `turn`, a quarter
   of it 90 degrees to the right, and the seam does not show. Shadows fall away from the sun.
3. The light pair by `SceneLightsTest`, its use in every shading model by `BuiltInShadersTest`; seen in toon.
4. `EnvironmentBlendTest`. 5. By pictures: pixelation, glow with vignette, half render scale, outlines, 600 x 900 and
   1600 x 500. 6 and 7 by tests. The panel and the editor's button were not clicked by hand on the desktop.
8. Phone (release): all skies draw as on the desktop. **Open:** the GPU budget (the phone was disconnected during the
   measurement) and coming back from the background. 9. `gradlew build` passes.

**Deviations:** none beyond the open checks.

**Phone budget** (release, with I3-796, 2026-12-17, about 1600 x 900): the day's sky costs 0.38 ms where it fills a
little less than half the picture (40 more of them: 29.7 to 44.7 ms, twice). The budget is 0.4 ms for half, so it is
right at it.
