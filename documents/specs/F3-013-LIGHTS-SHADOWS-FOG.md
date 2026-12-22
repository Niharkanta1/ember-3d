# F3-013 — Lights, shadow map and fog

- Status: Implemented 2026-12-04 (approved under the developer's standing approval of 2026-12-04; Q1 and Q2 as
  proposed); checked on desktop and the developer's phone
- Phase: 1
- Module / package: `ember-core` (`ember.render`, `ember.data`)
- Depends on: F3-010 (world pass), F3-011 (shaders and materials, the `lights`, `shadows` and `fog` chunks),
  ADR3-010 (one directional shadow map, stepped in the cartoon shader), ADR3-011, S3-01 (shadow map on the phone)
- Tasks: I3-130. (F3-012 is not used: I3-120 shares F3-011 with I3-110.)

## Goal
A game lights its world with entities: a `DirectionalLight`, `PointLight` or `SpotLight` component next to a
`Transform` places a light where the entity is and points it where the entity faces. One directional light casts a
shadow map that follows the camera, and fog fades distant models into the background. Scene-wide settings (ambient
light, fog, shadows) are one object, `renderer.lighting()`. This replaces F3-010's placeholder sun.

## Scope
- **Light components** (`ember.render`), registered with the component registry so prefabs can use them:
  - `DirectionalLight`: colour, intensity, `castsShadows`. Shines along the entity's world forward axis (+Z).
  - `PointLight`: colour, intensity, range. At the entity's world position.
  - `SpotLight`: colour, intensity, range, outer and inner cone half-angles in degrees. At the entity's world
    position, along its world forward axis.
  - Lights use the interpolated world matrix, like models, so moving lights are smooth.
  - Attenuation is gdx-gltf's: `intensity / (1 + d²)` for point and spot lights. `range` limits which objects a light
    reaches (for the light budget); it is not a fade.
- **Light budget per object:** a shader variant has a fixed number of light slots per kind, set by the quality tier
  (table below). Each model gets the directional lights (the shadow caster first), then the point and spot lights
  that reach it most strongly: `intensity × max(r, g, b) / (1 + d²)`, `d` from the light to the model's bounding
  sphere, lights farther than `range` from the sphere skipped. Changing lights never recompiles shaders.

  | Tier | Directional | Point | Spot | Shadow map |
  |---|---|---|---|---|
  | `LOW_POLY` | 2 | 4 | 2 | 1024² |
  | `SEMIREALISTIC` | 4 | 8 | 4 | 2048² |

- **Shadow map:** the first `DirectionalLight` with `castsShadows` (or the default sun) renders one shadow map with
  gdx-gltf's depth pass. It covers a square of `shadowDistance` metres around the point the camera looks at,
  `shadowDistance / 2` in front of the camera, and moves in whole texels so edges do not shimmer. Settings: on/off,
  distance, map size, bias. A second shadow-casting light is drawn without shadows (dev warning once). Shaders get
  `shadowMapFlag` and use their `EMBER_SHADOW_TERM` hook; the cartoon shader steps it (F3-011).
- **Fog:** linear fog from `fogStart` to `fogEnd` metres, shaped by `fogExponent`, in `fogColor`. A fog colour with
  alpha 0 (the default) means the renderer's clear colour, so models fade into the background. Shaders with the
  `fog` chunk apply it in `ember_writeColor`.
- **Ambient light:** colour and intensity.
- **The default sun:** when the world has no `DirectionalLight`, the engine adds one (the F3-010 placeholder: from
  above at an angle, intensity 3, casting the shadow map when shadows are on), so models are never black. Adding a
  `DirectionalLight` replaces it. `lighting.defaultSun = false` turns it off.
- **`Renderer.lighting()`** returns the `Lighting` settings, read every frame. They belong to the renderer, not to a
  scene: a game sets them in `Scene.enter` and `reset()` restores the defaults.
- **Dev overlay:** light count and whether the shadow pass ran, in the debug overlay's render line.

## Non-goals
- Cascaded shadow maps, point and spot light shadows, soft shadows beyond gdx-gltf's 4-tap PCF (semirealistic
  tier, Phase 10).
- Image-based lighting, sky and HDR environments (later Phase 1 task for the environment; Phase 10 for IBL).
- Light probes, baked lighting, light cookies, area lights.
- Vertex shaders that move vertices are not matched by the shadow pass (it uses gdx-gltf's depth shader).
- Lighting settings in scene data files (the scene format comes with the editor work).
- Height fog and exponential-squared fog.

## User-facing behaviour
- A new game with models and no lights looks as in F3-010, now with a shadow under each model.
- A torch is an entity with a `Transform` and a `PointLight`; parenting it to the player carries it along.
- Turning `lighting.shadows` or `lighting.fog` on or off compiles the new variants once (milliseconds, logged in dev
  runs); moving, adding and removing lights costs no compiles.
- Too many lights near one model: the weakest ones are dropped for that model only.

## API sketch
```java
/** A sun-like light shining along the entity's forward axis (+Z). Component. */
@PublicApi
public final class DirectionalLight {
    public final Color color = new Color(Color.WHITE);
    public float intensity = 3f;
    /** Whether it casts the shadow map; only the first such light does. */
    public boolean castsShadows = true;
}

/** A light at the entity's position, shining every way. Component. */
@PublicApi
public final class PointLight {
    public final Color color = new Color(Color.WHITE);
    /** Brightness at 1 m is intensity / 2; it falls off as 1 / (1 + d²). */
    public float intensity = 10f;
    /** Metres; objects farther away than this are not lit by it. */
    public float range = 10f;
}

/** A cone of light from the entity's position along its forward axis (+Z). Component. */
@PublicApi
public final class SpotLight {
    public final Color color = new Color(Color.WHITE);
    public float intensity = 20f;
    public float range = 15f;
    /** Half-angles in degrees: full light inside innerAngle, none outside outerAngle. */
    public float outerAngle = 30f;
    public float innerAngle = 20f;
}

/** Scene-wide light settings, from renderer.lighting(); read every frame. */
@PublicApi
public final class Lighting {
    public final Color ambientColor = new Color(Color.WHITE);
    public float ambientIntensity = 0.45f;
    /** Adds a sun when the world has no DirectionalLight. */
    public boolean defaultSun = true;

    public boolean shadows = true;
    /** Metres covered by the shadow map, centred ahead of the camera. */
    public float shadowDistance;   // 0: the graphics level's (F3-083); 30f until 2026-12-19
    /** Pixels, a power of two from 256 to 4096, or 0 (the default) for the tier's size. */
    public int shadowMapSize;
    /** Depth bias against shadow acne (stripes on lit faces), in metres. */
    public float shadowBias = 0.01f;   // a part of the map's depth until 2026-12-22

    public boolean fog = false;
    /** Alpha 0 (the default) uses the renderer's clear colour. */
    public final Color fogColor = new Color(0f, 0f, 0f, 0f);
    public float fogStart = 20f;
    public float fogEnd = 80f;
    /** 1 is linear; above 1 keeps near things clear longer. */
    public float fogExponent = 1f;

    /** Restores every default (the tier's shadow map size). */
    public Lighting reset();
}

// Renderer gains:   Lighting lighting();
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** nothing (default sun, shadows on); a light is `world.add(e, new PointLight())` next to a
  `Transform`; fog is `lighting.fog = true`.
- **Names:** directional, point, spot, ambient, range, intensity, cone angles, fog start and end: the common 3D terms
  (Unity, Godot, glTF `KHR_lights_punctual`).
- **Units and conventions:** metres, degrees (half-angles of the cone), forward = +Z of the entity as in F3-001; colours
  linear 0-1; intensity unitless.
- **Per-frame calls:** none needed; fields are read by the engine each frame. The engine's light gathering and budget
  allocate nothing after warm-up (allocation test).
- **Cost:** budget work is lights × models per frame (simple arithmetic); documented on `PointLight`. Changing
  `shadowMapSize` re-creates the shadow map's frame buffer.
- **Internal state:** plain data; gdx-gltf's light objects stay internal and are refreshed from the components.
- **Misuse:**
  - invalid settings (negative intensity or range, `fogEnd <= fogStart`, a shadow map size that is not a power of two
    in 256-4096, `innerAngle > outerAngle`): dev runs throw naming the field and value, for example
    `"PointLight on entity 12 ('torch'): range must be > 0, got -1.0"` or
    `"Lighting.fogEnd (10.0) must be greater than fogStart (20.0)"`; release builds log once and clamp;
  - two shadow casters: dev warning once, `"Only one DirectionalLight casts the shadow map; 'moon' (entity 4) is
    drawn without shadows"`;
  - a light without a `Transform`: ignored, like a model without one.

## Data model
- Components `DirectionalLight`, `PointLight`, `SpotLight` with colour (the `color` kind), floats and a boolean, in
  prefab JSON, for example `"PointLight": { "color": "#ffb060", "intensity": 8, "range": 6 }`.
- `Lighting` is engine state, not saved.
- Engine state, not saved: one gdx-gltf light object per light entity; per drawn model, a bounding sphere and an
  environment with its chosen lights; the shadow light and its frame buffer.

## Dependencies
- `ember.ecs` (Transform, families), `ember.data` (registration), gdx-gltf 2.3.0 (`DirectionalLightEx`,
  `DirectionalShadowLight`, `PointLightEx`, `SpotLightEx`, `FogAttribute`, `PBRFloatAttribute.ShadowBias`) inside
  `render.internal`; libGDX `Environment` and light attributes. No new libraries.

## Lifecycle/resource ownership
- Light components are plain data owned by the world.
- The renderer owns the gdx-gltf lights, the shadow light (with its frame buffer) and the per-model environments;
  they are made on demand, reused, and disposed with the world pass. A removed light entity's object is dropped at the
  end of the frame.
- The shadow frame buffer is a libGDX managed `FrameBuffer`, rebuilt after context loss by libGDX.

## Error handling
- Settings and component values are checked each frame (a few comparisons); see "Misuse".
- If the shadow frame buffer cannot be made (a driver without depth textures is not an issue: the depth is packed
  into RGBA), the error is logged once and shadows are turned off for the run.

## Performance considerations
- Per fragment the cost is the tier's light slots; empty slots cost a loop iteration with zero colour.
- The shadow pass adds one depth draw per model: S3-01 measured 60 fps on the developer's phone with 50 models and a
  2048² map; `LOW_POLY` uses 1024².
- Budget selection: for each model, a pass over the point and spot lights keeping the top N in a fixed array; no
  sorting of all lights, no allocation.
- **Allocation test:** gathering 20 lights and choosing budgets for 50 models allocates nothing per frame.

## Worked example
```java
// Scene.enter: an evening island with a torch and fog.
Lighting lighting = context.renderer().lighting();
lighting.ambientIntensity = 0.25f;
lighting.fog = true;
lighting.fogStart = 15f;
lighting.fogEnd = 60f;

int sun = world().create();
world().add(sun, new Transform().setRotation(30f, -40f, 0f));
DirectionalLight light = new DirectionalLight();
light.color.set(1f, 0.8f, 0.6f, 1f);
world().add(sun, light);

int torch = world().create();
world().add(torch, new Transform().teleport(2f, 1.5f, 0f));
world().add(torch, new PointLight());
```

## Acceptance criteria
1. **Lights:** directional, point and spot lights from components light models with every built-in shader and the
   demo's water, on desktop and the developer's phone; moving a light entity moves its light.
2. **Budget:** with more point lights than slots, each model gets the strongest ones near it; no recompiles.
3. **Shadows:** one shadow map follows the camera without shimmering at the default settings; the cartoon shader
   steps it; bias settings remove acne in the demo; shadows on/off works at run time.
4. **Fog:** fades models into the clear colour, or a given colour; on/off at run time.
5. **Default sun:** a world without lights looks lit; adding a `DirectionalLight` replaces it.
6. **Errors:** invalid values give the messages above.
7. **No allocation** in light gathering and budget selection per frame.
8. **Build:** the offline build passes with the architecture rules (gdx-gltf stays internal) and the Android check.

## Tests
- **Unit:** budget selection (strongest first, range cut-off, ties stable, slot limits); shadow centre texel
  snapping; `Lighting` validation messages and `reset()`; component validation messages.
- **Integration, headless:** gathering lights from a world (positions and directions from parented transforms, the
  default sun appearing and leaving, the shadow caster first, a second caster reported once); per-model environments
  keep the global attribute mask (so shader selection is unaffected); prefab JSON for the three components; the
  zero-allocation test.
- **Manual:** `demo-shaders` with a coloured point light per ring, a spotlight and the sun's shadow, plus fog, on
  desktop and the phone, with screenshots in the spec.

## Implementation notes
- **Engine side:** `render.internal.SceneLights` reads the light components and `Lighting` each frame, keeps one
  gdx-gltf light object per light entity, fills the frame environment and chooses each model's lights.
  `ModelLights` (one per drawn model) shares the frame environment's attributes and has its own point and spot
  lists; the world pass's sorter swaps it into the model's renderables after their shaders were chosen. The shadow
  light is gdx-gltf's `DirectionalShadowLight`, rendered by its `SceneManager` when it is in the environment.
- **Shader variants:** the tier's light slots are the variant's `numDirectionalLights`, `numPointLights` and
  `numSpotLights`, so lights never cause compiles.
- **Checked (2026-12-04):**
  - desktop (RTX 4070, GL 3.3 core): sun with shadow map, four moving coloured point lights, a spotlight and fog;
    52 colour draw calls plus the shadow pass, 181 fps with vsync, engine 0.15 ms (`F3-013-desktop.png`);
  - the developer's phone (Adreno 620, ES 3.2): the same scene at 60 fps, engine 15.9 ms (vsync)
    (`F3-013-phone.png`);
  - no shadow acne at the default bias in the demo; shadow edges are pixelated at 1024² over 30 m (by design for
    `LOW_POLY`).
- **Tests:** `LightingTest` (2), `SceneLightsTest` (7: default sun, caster order, parented lights, budget, texel
  snapping, fog and environment masks, validation, zero allocation); the schema, prefab and context tests list the new
  components.
- **Deviations:** `Lighting.shadowMapSize` uses 0 for "the tier's size" instead of a tier-dependent default, so
  `Lighting` needs no tier. The debug overlay's light count and shadow flag are not added (the render line still
  counts colour draws only).
- **Not checked:** a forced context loss with the shadow frame buffer; the API 23 emulator; `SEMIREALISTIC` slots.

**Shadows touch what casts them (2026-12-19, reported by the developer from `demo-ground`)**
- The bias of 0.002 of the map's depth (90 m at the default distance) let 18 cm of light in under everything, so
  shadows began beside crates and characters. The default is now 0.0005 (4.5 cm).
- Every plain shadow sample now follows the surface's slope to its texel, as the soft edges of F3-073 did already
  (`ember/shadows.glsl`); without that the small bias would give stripes.

**The bias is metres (2026-12-22, a gap reported by the developer from `demo-physics` in the editor)**
- 0.0005 was a part of the map's depth, which is the shadow distance and 60 m more: 4.5 cm at 30 m, but 6 cm at the
  60 m of the High level (F3-083). Only faces turned away from the sun are drawn into the map, so the ground right
  behind a crate's bottom edge was within the bias, and lit. The bodies do not float: 37 crates at rest had their lowest
  corner 0.5 cm in the ground (median).
- `Lighting.shadowBias` is now in metres, 0.01 by default, the same at every shadow distance. No scene set its own.
- 1 cm alone gave faint stripes on demo-ground's steep curved wall. Where the sun stands less than 27 degrees above a
  surface, the bias now grows with the slope, up to 6 times (`ember_shadowBias` in `ember/shadows.glsl`).
- Compared with the old bias on desktop at High and Low, by script: every game and demo except the platformers, which
  stayed on their titles. The steeper bias was then checked in five of them. **Not checked on a phone**: neither the
  look nor the cost of the few more operations per pixel, which `ember.ground` has too.

## Risks/open questions
- **Q1 — where the settings live.** Proposed: `renderer.lighting()`, set by scenes. Alternative: a settings component
  on a world entity, so each scene's world keeps its own; it can be added later without breaking this.
- **Q2 — light slots.** Proposed: fixed per tier (table above). Alternative: `EngineConfig` overrides; add when a game
  needs them.
- **Popping:** a light dropping out of a model's budget switches off at once. With 4 or more slots this is rare in
  the planned games; a fade can come later.
- **Shader selection with per-model environments:** the engine swaps each draw's environment after the shader is
  chosen, which works only while all environments carry the same attribute types. A test guards it.
