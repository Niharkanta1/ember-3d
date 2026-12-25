# 01 — Rendering and cameras

This chapter covers what Phase 1 delivers: glTF models, materials and shaders (built-in and your own), the cartoon
look, lights, shadows and fog, outlines, post effects, decals, instancing, the top-down and orbit cameras, picking,
debug drawing, and levels built in Blender. It follows the two Phase 1 demos, `demo-shaders` and `demo-viewer`.

> Status: approved by the developer at the Phase 1 gate (G3-1, 2026-12-14). Written from
> the delivered code, `demo-shaders`, `demo-viewer` and `demo-empty`.

Conventions used everywhere: Y is up, units are metres, angles are degrees, and an entity's forward is its
`Transform`'s +Z.

## 1. What you get in Phase 1
- **Models:** glTF 2.0 files (`.gltf` or `.glb`) through gdx-gltf, drawn by the `Model` component, with skinning and
  morph targets.
- **Materials and shaders:** material files pick a shader and set its parameters; shader files describe GLSL
  programs built from the engine's chunks. Ten built-in shading models and six post effects; your game can add
  its own of both.
- **The cartoon look:** toon shading with banded light, rim light and hard highlights; inverted-hull outlines; a
  screen-space edge effect.
- **Lights:** a directional sun with shadows, point and spot lights, ambient light and distance fog.
- **Post effects:** glow, pixelate, edges, colour grading, vignette and fade, in a chain you control.
- **Decals** (scorch marks, footprints) and **instancing** (many copies of one model in one draw).
- **Cameras:** a top-down rig with dead zone, look-ahead and bounds; an orbit camera; camera shake.
- **Picking** (what is under the pointer), **3D debug drawing**, and render panels in the dev tools.
- **Levels from Blender:** glTF nodes with custom properties become entities, prefabs, lights and spawn points.
- Two demos: `demo-shaders` (every shader, effect and camera) and `demo-viewer` (a room with everything together,
  the Phase 1 exit demo).

Not in this chapter: collision, the player character, particles and positional sound came in Phase 2 (chapter 02).
The semirealistic look is in [chapter 10](10-semirealistic.md).

## 2. Running the demos
```powershell
.\gradlew.bat :demos:demo-viewer:desktop:run
```
```powershell
.\gradlew.bat :demos:demo-shaders:desktop:run
```
Both start dev builds: F3 shows the overlay (frame time, render calls), F1 the dev tools, F12 takes a screenshot.

**demo-viewer:** a pawn walks a loop through two rooms; the top-down camera follows it. Click or tap a floor, wall or
prop to leave a scorch mark (at most 64; the oldest go first). X, or a double tap, shakes the camera.

**demo-shaders:** a stage with every built-in shader, the post-effect presets and both cameras; the caption at the
bottom lists its keys.

On Android (a phone over USB, or the emulator from chapter 00):
```powershell
.\gradlew.bat :demos:demo-viewer:android:installDebug
```
Start the emulator with the host GPU, or the GLES 3.0 path is not available. `-no-snapshot` boots it fresh: a
saved snapshot can leave adb showing the emulator as offline.
```powershell
emulator -avd ember-api23 -gpu host -feature GLESDynamicVersion -no-snapshot
```
**Launch scripts:** the repository root has scripts that do these steps for you. Each takes a demo name
(`demo-empty`, `demo-shaders`, `demo-viewer` or `demo-arena`; `demo-viewer` when left out):
```powershell
.\run-desktop.bat demo-shaders
```
```powershell
.\run-emulator.bat demo-viewer
```
```powershell
.\run-phone.bat demo-viewer
```
`run-emulator.bat` starts `ember-api23` if it is not running, waits for it to boot, installs and starts the demo.
`run-phone.bat` installs and starts it on a phone over USB; give the adb serial as a second argument when more than
one device is connected.

## 3. Models
A model is an asset of manifest type `model`:
```json
{ "id": "model.crate", "path": "models/crate.gltf", "type": "model", "group": "global" }
```
An entity draws it with a `Transform` and a `Model`:
```java
int crate = world().create();
world().add(crate, new Transform());
world().add(crate, new Model("model.crate"));
```
Usually you write it as a prefab instead (`prefabs/crate.json`):
```json
{
 "version": 1,
 "components": {
  "Model": { "asset": "model.crate" },
  "Outline": { "width": 2.5 }
 }
}
```
```java
int crate = context.prefabs().spawn(world(), "prefab.crate", 2f, 0f, 3f);
```
A prefab can also have [children](editor/prefabs.md), such as a lamp on a post.
`Model`'s fields:

| Field | Default | Use |
|---|---|---|
| `asset` | — | the model asset ID |
| `material` | null | a material asset ID for every part of the model (section 4) |
| `visible` | true | hidden models keep their instance, so showing them again is cheap |
| `flash` | white, alpha 0 | a colour mixed in after lighting, for hit flashes; alpha is the strength |
| `instanced` | false | draw with every other instanced copy of the same model and material (section 10) |
| `node` | null | draw one node of the file only; levels use it (section 13) |

The colours and textures of the glTF file's materials are used by every shader. Export from Blender with
"glTF Separate" or "glTF Embedded", Y up (the exporter's default).

## 4. Materials and the cartoon look
**Which shader draws a model part**, first match wins:
1. `Model.material`, if set;
2. the glTF material's custom property `ember.material` (in Blender: the material's custom properties, exported as
   `extras`);
3. a material asset named `material.<glTF material name>`, if the manifest has one;
4. `EngineConfig.defaultShader`.

For the cartoon look, set the default shader in your game's config, as `demo-viewer` does:
```java
config.defaultShader = "ember.toon";
```
Every model then has banded light, rim light and hard highlights, with the colours from its glTF materials, and no
material files are needed.

**A material file** (`materials/lamp.material.json`, manifest type `material`) picks a shader and sets its
parameters and render state:
```json
{ "version": 1, "shader": "ember.emissive",
  "params": { "emission": "#ffd27a", "emissionStrength": 1.6, "toon": 1 } }
```

| Key | Values |
|---|---|
| `shader` | a built-in shader ID or your own shader asset |
| `params` | numbers, vectors (arrays), colours (`"#rrggbb"`, `"#rrggbbaa"`) and texture asset IDs |
| `blend` | `opaque` (default), `alpha`, `additive`, `multiply` |
| `cull` | which faces are culled |
| `depthTest`, `depthWrite` | depth state; transparent materials usually set `"depthWrite": false` |
| `queue` | draw order among transparent materials |
| `occlusion` | `false`: corners and gaps are not darker on it (`SEMIREALISTIC`) |

`Material.setBlend`, `setCull`, `setDepthTest`, `setDepthWrite` and `setQueue` work while the game runs: the change
shows from the next frame on every model that uses the material, instanced ones too.

**Built-in shaders:**

| ID | What it is | Parameters |
|---|---|---|
| `ember.toon` | the cartoon look | `bands` (3), `bandSoftness`, `highlightThreshold`, `highlightStrength`, `shadowBrightness`, `rimColor`, `rimWidth`, `rimStrength` |
| `ember.pbr` | physically based (glTF metallic-roughness) | from the glTF material |
| `ember.unlit` | colour or texture, no light | — |
| `ember.emissive` | glows by itself; lamps, eyes, screens | `emission`, `emissionStrength`, `emissionTexture`, `toon` (1: toon bands under the glow) |
| `ember.dissolve` | burns away along noise | `amount` (0 to 1), `edgeColor`, `edgeWidth`, `edgeStrength`, `noiseScale`, `toon` |
| `ember.scroll` | a scrolling texture; lava, conveyor belts | `texture`, `speed`, `textureScale`, `emissionStrength` |
| `ember.rim` | a coloured rim; shields, selection | `rimColor`, `rimPower`, `rimStrength` |
| `ember.water` | cartoon water with foam at the shore | `shallow`, `deep`, `foam`, `depthFade`, `foamWidth`, `crestFoam`, `waveScale`, `waveSpeed`, `waveStrength`, `clarity`, `toon` |
| `ember.hologram` | see-through scan lines | `color`, `lineDensity`, `lineSpeed`, `lineStrength`, `rimPower`, `flicker`, `alpha` |
| `ember.outline` | the outline hull (section 6); used by `Outline`, not set by hand | — |

`ember.water` needs `"blend": "alpha"` and reads the scene's depth to find the shore (`demo-shaders`'
`materials/sea.material.json`).

**Per-entity values:** a `MaterialParams` component overrides parameters for one entity without a new material,
for example a dissolve amount that rises over time:
```java
MaterialParams params = world().add(entity, new MaterialParams());
params.set("amount", 0.4f).set("edgeColor", Color.ORANGE);
```
Setting values does not allocate; set them every frame if you like.

**Hit flashes:** set `Model.flash` (alpha is the strength, 0 is off). `kit.common`'s `HitFlashSystem` does it from a
`HitFlash` component. Every shader that writes its colour through `ember_writeColor` shows it, your own included.

**See-through window:** keeps the player in sight behind trees and walls. Materials of things that may stand in the way
set the parameter `seeThrough` to 1 (`ember.toon`, `ember.pbr` and `ember.unlit` have it); ground and characters should
not. Turn the window on in `enter`, before the warm-up, and give it the player's chest every frame:
```java
context().renderer().seeThrough().setEnabled(true);                                   // enter
context().renderer().seeThrough().setFocus(player.x, player.y + 1.2f, player.z);      // update
```
`setStyle` chooses `DITHERED` (the default), `CUT` or `SMOOTH` (drawn dithered on phones), `setRadius` the size as a
share of the screen's height, and `setMask` the shape: `"ember.window-soft"`, `"ember.window-leafy"` or a texture of
yours, white where it is open. Keep it to things that really stand in the way: each opened part is drawn twice. The window belongs to the renderer: turn it off in `exit`. The Lighting panel has all of
it under "See-through window"; `demo-ground` (key V) shows the looks.

**Warming up:** shader variants compile at first use. Call `context.renderer().materials().warmUp(world())` at the
end of a scene's `enter` so the first frame does not stall.

`warmUp` compiles for the models in the world at that moment, one entity at a time. It misses what appears later, and
the variants of instanced models, `ModelInstances` (grass) and particles. If your game brings such things in while
playing, set one of each in the camera's view and draw them for two frames behind the loading screen instead; chapter
05b, section 15 shows how and what it saved.

## 5. Lights, shadows and fog
Lights are components on entities with a `Transform`; they shine along the entity's forward (+Z):
```java
int sun = world().create();
Transform t = new Transform();
t.position.set(10f, 16f, 7f);
t.lookAt(0f, 0f, 0f);
world().add(sun, t);
DirectionalLight light = new DirectionalLight();
light.color.set(1f, 0.93f, 0.82f, 1f);
light.intensity = 3.2f;
world().add(sun, light);
```

| Component | Fields (defaults) |
|---|---|
| `DirectionalLight` | `color`, `intensity` (3), `castsShadows` |
| `PointLight` | `color`, `intensity` (10), `range` (10 m) |
| `SpotLight` | `color`, `intensity` (20), `range` (15 m), `outerAngle` (30), `innerAngle` (20) |

The low-poly tier has slots for 2 directional, 4 point and 2 spot lights; beyond that, the strongest
lights for the camera are kept (brightness over distance squared), the rest are left out. Without a directional light, `Lighting.defaultSun` lights the scene.

Scene-wide settings are in `context.renderer().lighting()`:

| Field | Default | Use |
|---|---|---|
| `ambientColor`, `ambientIntensity` | white, 0.45 | light everywhere; 0.35 suits a toon scene with a sun |
| `defaultSun` | on | the sun used when there is no `DirectionalLight` |
| `shadows`, `shadowDistance` | on, 0 (the graphics level's: 25, 40 or 60 m) | the sun's shadow, out to this distance from the camera |
| `shadowMapSize` | 0 (the graphics level's size: 1024 at Low, 2048 at Medium and High) | otherwise a power of two from 256 to 4096 |
| `shadowBias` | 0.01 (metres) | raise it if surfaces show shadow stripes ("acne"); too high, and shadows start away from what casts them |
| `fog`, `fogColor`, `fogStart`, `fogEnd`, `fogExponent` | off | distance fog |

**Graphics levels.** `GraphicsLevel` `LOW`, `MEDIUM` and `HIGH` set render scale, shadows, grass and more together. Phones
start at `MEDIUM`, desktops at `HIGH`; `EngineConfig.graphicsLevel` names another. A settings menu calls:

```java
renderer.setGraphicsLevel(GraphicsLevel.LOW);   // from the next frame on
renderer.setRenderScale(0.5f);                  // optional, after it: the game's own resolution setting
```

`renderer.graphics()` holds the level's values. Grass, trees and areas follow it when they are next made. Draw
vertex-coloured ground with the shader `ember.ground`: it looks like `ember.toon` and costs a phone far less, but only the
sun and ambient light reach it.

`lighting.reset()` puts everything back to the defaults; call it when a scene starts if a scene before it changed
them.

## 6. Outlines
Add an `Outline` component to a model's entity:
```java
Outline outline = world().add(entity, new Outline());
outline.width = 3f;          // pixels on screen, not metres (default 2)
outline.color.set(Color.BLACK);
```
The outline is the model drawn again, slightly larger and inside out (an "inverted hull"), with normals averaged
per corner so hard-edged boxes get closed outlines. Its width stays the same in pixels at any distance.

For lines inside shapes and where objects overlap, add the `ember.edges` post effect (section 7): it finds edges in
the depth picture. `demo-shaders` uses both.

## 7. Post effects
Post effects run on the finished picture, in order:
```java
PostEffects post = context.renderer().postEffects();
post.add("ember.glow").set("threshold", 0.9f).set("intensity", 1.1f);
post.add("ember.vignette").set("strength", 0.45f);
PostEffect fade = post.add("ember.fade").set("color", 0f, 0f, 0f, 1f);
fade.set("amount", 0.5f);   // every frame, while fading
fade.enabled = false;       // off without removing it
```
`PostEffects` also has `insert`, `remove`, `clear`, `size`, `get` and `find`.

| ID | Parameters |
|---|---|
| `ember.glow` | `threshold`, `softness`, `intensity`, `radius`, `tint` |
| `ember.pixelate` | `pixelSize`, `colorLevels`, `palette` (a texture), `paletteSize` |
| `ember.edges` | `color`, `width`, `depthThreshold`, `creaseThreshold`, `fadeStart`, `fadeEnd` |
| `ember.grade` | `exposure`, `contrast`, `saturation`, `tint`, `lut` (a texture), `lutStrength` |
| `ember.vignette` | `color`, `strength`, `radius`, `softness` |
| `ember.fade` | `color`, `amount` (0 to 1) |
| `ember.fxaa` | `soften` (0 to 1): smooth edges in the finished picture |
| `ember.focus` | `distance`, `range`, `blur`: depth of field, semirealistic tier only |
| `ember.motion` | `strength`: motion blur by the camera, semirealistic tier only |

**Smooth edges** need no effect. `GraphicsSettings.samples` (1, 2 or 4) draws each point several times, on desktops;
`fxaa` smooths the finished picture. The semirealistic tier starts with both, the low-poly tier with neither.
`depthOfField` and `motionBlur` say whether `ember.focus` and `ember.motion` may run; motion blur is off until the player
wants it. For a settings menu, keep the player's choice with the engine's own keys:
```java
GraphicsSettings g = context.renderer().graphics();
g.motionBlur = true;
context.renderer().setGraphicsLevel(context.renderer().graphicsLevel());   // now it counts
EngineSettings.saveSmoothing(context.saves().settings(), context.renderer());
context.saveSettings();
```
The engine applies them at the next start. Call `EngineSettings.applySmoothing(...)` yourself after changing the graphics
level, since each level has values of its own.

Your own post shaders are added the same way, by their asset ID (section 9).

## 8. Effects with the built-in shaders
`demo-shaders` shows each of these; its `materials/` folder has a file for every one.
- **Water:** `ember.water` on a flat mesh, alpha blend. Foam forms where it meets other geometry.
- **Dissolve:** `ember.dissolve`, with `amount` raised from 0 to 1 through `MaterialParams`.
- **Lava and belts:** `ember.scroll` with a texture and a `speed`.
- **Shields and selection:** `ember.rim`.
- **Lamps and eyes:** `ember.emissive`; with `ember.glow` in the post chain, bright parts bloom.
- **Holograms:** `ember.hologram`.
- **Hit flash:** `Model.flash` (section 4).

## 9. Writing your own shaders
A game's shader is two kinds of asset: a **shader file** that describes the program, and **GLSL files** with the
code. `demo-shaders` has two complete examples: `shaders/water.*` (a lit surface shader) and `shaders/scanlines.*`
(a post effect).

### 9.1 The shader file
`shaders/water.shader.json`, manifest type `shader`:
```json
{
  "version": 1,
  "vertex": "ember/standard.vert",
  "fragment": "glsl.water.frag",
  "features": ["lit", "fog"],
  "params": {
    "shallow": { "type": "color", "default": "#5fd3e8" },
    "deep": { "type": "color", "default": "#1b4f8a" },
    "waveScale": { "type": "float", "default": 0.4 },
    "alpha": { "type": "float", "default": 0.85 }
  },
  "fallback": "ember.unlit"
}
```

| Key | Meaning |
|---|---|
| `vertex`, `fragment` | GLSL sources: engine files (`ember/standard.vert`, `ember/post.vert`) or your `glsl` assets |
| `features` | what the shader supports: `lit`, `skinned`, `instanced`, `shadowed`, `fog`, `transparent`, `sceneDepth` (reads the scene's depth), `seeThrough` (the see-through window opens it; brings the parameter `seeThrough`), `tinted` (takes on `Model.tint`; brings the parameter `tinted`), `post` (a post effect). The engine compiles a variant per combination it needs. |
| `params` | parameters with a `type` and a `default`; materials and `MaterialParams` set them |
| `tiers` | the quality tiers the shader is for |
| `hdr` | `true` for a post effect that works on light on `SEMIREALISTIC`: it runs before the tone map and reads and writes colours above 1; `ember/exposure.glsl` has `ember_toLight` and `ember_toScreen` for them (inside `#ifdef EMBER_HDR`) |
| `fallback` | the shader used in release builds if this one fails to compile (else `ember.unlit`) |

Register both files in the manifest:
```json
{ "id": "glsl.water.frag", "path": "shaders/water.frag", "type": "glsl", "group": "global" },
{ "id": "glsl.waves.glsl", "path": "shaders/waves.glsl", "type": "glsl", "group": "global" },
{ "id": "shader.water", "path": "shaders/water.shader.json", "type": "shader", "group": "global" }
```
A material then uses it with `"shader": "shader.water"`.

### 9.2 GLSL rules
- **No `#version` line.** The engine adds the right one for OpenGL 3.3 and OpenGL ES 3.0, and defines that make one
  source work on both (`in`/`out`, `texture`, `out_FragColor`).
- **Includes:** `#include "ember/<chunk>.glsl"` for the engine's chunks, `#include "glsl.<file>"` for your own
  `glsl` assets.
- **Parameter `x` is the uniform `u_x`:** `waveScale` above is `u_waveScale` in GLSL. The chunks declare them.
- **Built-in uniforms:** `u_time` (seconds, wrapped every hour), `u_deltaTime`, `u_screenSize`, `u_cameraPosition`,
  `u_cameraNearFar`.
- **Varyings** from the standard vertex stage: `v_position` (world), `v_normal`, `v_texCoord0`.
- **Grey pictures are read in colour:** a grey PNG named as a texture parameter gives its grey in `.r`, `.g` and `.b`
  and 1 in `.a` (grey with alpha keeps its alpha). Read masks and noise from `.r`, never from `.a` alone.
- **Write the colour with `ember_writeColor(vec3 color, vec4 baseColor)`**, from `ember/output.glsl`: it applies
  fog, the hit flash and the output conversion. `baseColor`'s alpha is the pixel's alpha.

### 9.3 The chunks
| Chunk | Gives you |
|---|---|
| `common` | constants and small helpers |
| `transform`, `skinning`, `morph`, `instancing` | vertex transformation (the standard vertex stage uses them) |
| `lights` | `ember_diffuseLight(n)`: all the lights on a normal, with shadows |
| `shadows`, `fog` | used by `lights` and `output` |
| `pbr`, `toon` | the built-in lighting models |
| `noise` | `ember_hash`, `ember_valueNoise`, `ember_gradientNoise`, `ember_fbm` |
| `uv` | `ember_scrollUV`, `ember_flipbook`, `ember_projectedUV` |
| `screen` | `ember_screenUV`, `ember_linearDepth` |
| `scene_depth` | `ember_fragmentDistance`, `ember_sceneDistanceBehind`, `ember_thickness` (needs the `sceneDepth` feature) |
| `output` | `ember_writeColor` |
| `see_through` | `seeThroughAlpha()`: call it first in `main` and multiply `baseColor.a` by it (needs the `seeThrough` feature) |
| `post` | for post effects: `u_source`, `u_depth`, `u_texelSize`, `ember_sceneDistance(uv)` |

**Hooks:** define these before including `ember/lights.glsl` to change how light falls without rewriting it:
`EMBER_DIFFUSE_TERM(NdotL)`, `EMBER_SPECULAR_TERM`, `EMBER_SHADOW_TERM`. The demo's water uses a two-step light:
```glsl
#define EMBER_DIFFUSE_TERM(NdotL) (0.65 + 0.35 * step(0.4, (NdotL)))
#include "ember/lights.glsl"
#include "ember/output.glsl"
#include "glsl.waves.glsl"

void main()
{
	float h = waves(v_position.xz * u_waveScale);
	vec3 n = ...;   // the wave normal, from the height around this point
	vec3 colour = mix(u_deep.rgb, u_shallow.rgb, smoothstep(-0.15, 0.25, h));
	ember_writeColor(colour * ember_diffuseLight(n), vec4(colour, u_alpha));
}
```

### 9.4 A post effect
A post shader lists the feature `post`, uses the vertex stage `ember/post.vert`, reads the picture so far from
`u_source` and writes `out_FragColor`. A shortened version of `demo-shaders`' scanlines (the demo's files add a
screen curve and an optional flicker, the `curve` and `flicker` parameters):
```json
{ "version": 1, "vertex": "ember/post.vert", "fragment": "glsl.scanlines.frag", "features": ["post"],
  "params": { "lineCount": { "type": "float", "default": 180 }, "darkness": { "type": "float", "default": 0.3 } } }
```
```glsl
#include "ember/post.glsl"

varying vec2 v_uv;

void main()
{
	vec3 c = texture(u_source, v_uv).rgb;
	c *= 1.0 - u_darkness * (0.5 + 0.5 * cos(v_uv.y * u_lineCount * 6.2831853));
	out_FragColor = vec4(c, 1.0);
}
```
```java
context.renderer().postEffects().add("shader.scanlines").set("darkness", 0.4f);
```

### 9.5 Errors and hot reload
- A compile or link error logs the shader ID, the variant's defines, and the file and line of each driver message.
- Dev runs draw the failed shader as magenta and black checks; release builds use its `fallback`.
- In a dev run, saving a GLSL, shader or material file recompiles what uses it on the next frame. A failed compile
  keeps the old version and logs the error, so you can fix a typo without restarting.
- The dev tools' **Shaders** panel lists the compiled variants (`renderer().shaderVariants()`,
  `materials().shaderReport`).

## 10. Decals and instancing
**Decals** are flat textures laid on surfaces, all drawn in one call:
```java
DecalStyle scorch = new DecalStyle("texture.scorch").setSize(1.2f).setLifetime(20f, 2f);   // seconds, fade
Decals decals = context.renderer().decals();
decals.setCapacity(64);                                    // the oldest go first when full
decals.spawn(scorch, x, y, z, 0f, 1f, 0f, rotationDegrees); // position, surface normal, turn
```
`Decals` also has `despawn`, `clear` and `count`. `demo-viewer` puts a mark where the pointer picks a surface
(section 12).

**Instancing:** set `Model.instanced = true` on many identical objects (projectiles, coins, grass). All instanced
entities with the same asset and material draw in one call per model part. They do not get `MaterialParams`,
`flash`, an `Outline`, point or spot lights (they get the sun, ambient and fog); dev runs log once when one is set
anyway. They cast shadows when `renderer.graphics().instancedShadows` is on (*High*). The shader must list the feature
`instanced` (the built-ins do).

**Team colours:** `Model.tint` multiplies the model's colours, on parts whose material sets `"tinted": 1` (`ember.toon`,
`ember.pbr`, `ember.unlit`, and shaders with the feature `tinted`). Instanced copies each have their own.
With `"tinted": 2` only a part takes the colour: the alpha of each vertex colour says how much, 0 for skin and iron, 1
for a tunic or a flag, and the picture stays solid. One model and one draw call then serve all teams.

**Detail by distance:** `DetailLevels` beside a `Model`, instanced or not, animated or not, names a `middle` and a `far`
model and the sizes on the screen below which they are drawn. One passes into the other within `blend` seconds (0.2).
Blender makes both, from the asset browser of the editor (`guide/editor/assets.md`) or with
`./gradlew makeDetail -Pgame=my-game -Pmodel=model.rock`. On a phone this is what lets hundreds of units through; aim at
1000 triangles for the middle one and 300 for the far.

Without values of its own a model changes at 20% and 8% of the screen's height; `middleBelow` and `farBelow` change it.
On a phone, 200 units drew in time only with 30% and 14% (`demo-strategy`).
`renderer.graphics().detail` changes it for all models at once: with 2 they stay detailed twice as far away.

**Large levels** of thousands of things that stand still:
- **`Model.fixed`** says that a model never moves. Fixed models of one material within 16 m are drawn as one mesh, made
  before the first frame. They are still entities of their own: rays, colliders and your code find each. If a fixed one
  moves all the same, the log warns once, and it is drawn by itself from then on. Not joined are models with
  `DetailLevels`, `MaterialParams`, an `Outline`, a tint or an animation, instanced ones, and materials that sway in the
  wind or are transparent.
- **Behind walls** nothing is drawn on `SEMIREALISTIC` on a desktop. The graphics card is asked about the box of each
  thing in the same frame, so nothing appears late round a corner. It switches itself off while less than a tenth is
  hidden, as in open country; `renderer.graphics().occlusionQueries = false` switches it off for good.
- Use `instanced` for things of which there are many, `fixed` for walls and floors, `DetailLevels` for what has more
  than about 2000 triangles. The debug overlay counts *draw calls*, *hidden* and *joined*.

**Dark ground, as in a fog of war:** `renderer.groundShade()` darkens the world by a grid seen from above, one byte a
cell, eased over time. `kit.strategy`'s `FogOfWar.shade` fills it (chapter 09).
```java
GroundShade shade = context.renderer().groundShade();
shade.set(-48f, -48f, 96, 96, 1f);                    // corner, cells, metres a cell; in Scene.enter
shade.cells().put(cellZ * 96 + cellX, (byte) 90);     // 0 black, 255 as it is
shade.changed();
```

**Hundreds of animated units:** see chapter 02, "Crowds".

**Surfaces made of pictures:** a material with the shader `ember.surface` has a colour, a normal and a picture for
occlusion, roughness and metal; the editor makes one of a folder ([Materials](editor/materials.md#make-one-of-pictures)).
A decal can have such a material too. It is lit then, so a puddle mirrors the sky:
```java
renderer.decals().spawn(DecalStyle.ofMaterial("material.puddle").setSize(2f), x, y, z, 0f, 1f, 0f, 0f);
```
Beside each picture lies a packed `.ktx` for desktop graphics cards, a quarter of the size; `gradlew packTextures` makes
those that are missing. A game without them, and every phone, reads the pictures.

## 11. Cameras
Cameras are components; a system moves the renderer's camera from them.

**Top-down** (`demo-viewer`):
```java
int camera = world().create();
TopDownCamera rig = world().add(camera, new TopDownCamera());
rig.target = world().ref(player);
rig.focusOffset.set(0f, 0.8f, 0f);   // look at the chest, not the feet
rig.yaw = 180f;                      // 0 looks along +Z
rig.pitch = 58f;
rig.distance = 15f;
rig.deadZone.set(1.2f, 0.8f);        // metres the target moves before the camera follows
rig.smoothing = 5f;
rig.lookAhead = 2.5f;                // lead the target in the direction it moves
rig.lookAheadSpeed = 2.5f;           // the speed at which the lead is full
rig.bounds = new Rectangle(-7f, -4f, 14f, 8f);   // the focus stays inside (x, z)
CameraShake shake = world().add(camera, new CameraShake());
world().addSystem(new TopDownCameraSystem(world(), context.renderer().camera(), context.time()));
```
Other `TopDownCamera` fields: `fieldOfView`, `lookAheadSmoothing`, `aim` (a point to lean towards, for twin-stick
aiming), `pixelSnap`, `enabled`. Defaults: distance 14, pitch 55.

**Orbit** (`demo-shaders`): drag to turn, wheel or pinch to zoom.
```java
OrbitCamera orbit = world().add(camera, new OrbitCamera());
orbit.distance = 12f;
orbit.autoRotate = 10f;   // degrees per second while the user does nothing
world().addSystem(new OrbitCameraSystem(world(), context.renderer().camera(), context.time(), context.input()));
```
It circles `focus`, or follows an entity when you set `target` (`orbit.target = world().ref(player)`; `focus` is
then written every frame). Its other fields include `focusOffset`, `yaw`, `pitch` (30), `minPitch`/`maxPitch`
(5/85), `minDistance`/`maxDistance` (2/60), `smoothing`, `pointerInput`, `dragDegreesPerPixel`, `wheelZoom`,
`autoRotatePause`, `pixelSnap` and `enabled`.

**Shake:** `shake.addTrauma(0.6f)` on an entity with `CameraShake` next to the camera component. Trauma adds up to 1
and fades on its own. Tune it with `maxOffset` (0.3 m at full trauma), `maxRoll` (2 degrees), `frequency` (12 Hz)
and `decay` (1.5 trauma lost per second).

**Strategy** (a free camera over a map, F3-144):
```java
StrategyCamera rig = world().add(world().create(), new StrategyCamera());
rig.bounds = new Rectangle(0f, 0f, 128f, 128f);
rig.dragAction = "camera.drag";      // an action on MOUSE_MIDDLE: drags the ground
rig.fingerDrag = context.input().touchControlsActive();   // one finger drags too
world().addSystem(new StrategyCameraSystem(world(), context.renderer().camera(), context.time(), context.input())
        .setGround((x, z) -> ground.height(x, z)));
// each frame
context.input().axis2("camera", rig.move);
rig.turn = context.input().axis("turn");
```
The wheel zooms towards the pointer; two fingers move, zoom and turn; the mouse at the screen's edge moves
(`screenEdge`). `jumpTo` and `glideTo` go to a place. It runs on real time, so it moves while the game is paused.

`Gestures` tells taps, double taps, long presses, drags and two fingers apart, for the game's own use:
```java
gestures.update();                                 // once a frame, first
if (gestures.tapped(at)) select(at);
if (gestures.dragging(from, to) && gestures.dragHeld()) drawFrame(from, to);   // began with a long press
```

## 12. Picking, debug drawing and the dev tools
**Picking** finds the entity under a ray, such as the pointer:
```java
Ray ray = new Ray();
PickHit hit = new PickHit();
Picking picking = context.renderer().picking();
if (picking.pick(world(), context.input().pointerRay(ray), hit)) {
    // hit.entity, hit.distance, hit.point
}
```
`pick(world, ray, filter, hit)` skips entities the filter rejects; `bounds` and `localBounds` give an entity's box.
Picking tests the boxes around models, not their triangles, so a click near the corner of a round pillar can hit the
air inside its box. `demo-viewer`'s `faceNormal` shows how to find the face of the box that was hit, to orient a
decal.

**Debug drawing** through `context.debug()`, from any code: `rect`, `line`, `circle`, `box`, `sphere`, `axes`,
`ray`, `cross`. Shapes are in world space, last one frame and draw on top of everything while the overlay is on
(F3); otherwise the calls do nothing, so game code never checks first. `rect`, `circle` and the four-number `line`
lie on the ground (y = 0):
```java
context.debug().box(bounds, Color.YELLOW);
```

**Dev tools (F1):** panels for Entities, Inspector, Time, Frame, Debug draw, Events, Assets, Camera, Lighting and
Shaders. Ctrl+click in the game selects the entity under the pointer in the Inspector. The Lighting panel changes
`Lighting` and lights live; the Camera panel shows the rig's values.

## 13. Levels from Blender
A level is a glTF model whose nodes become entities. Build it in Blender, give objects **custom properties**
(exported as glTF `extras` when "Custom Properties" is ticked in the exporter), and load it:
```java
Level level = new LevelLoader(context.assets(), context.prefabs())
        .setStrict(context.config().devMode)
        .load(world(), "level.viewer-room");
IntArray spawn = level.spawnPoints("player", new IntArray());
```

| A node with... | becomes |
|---|---|
| `prefab: "prefab.crate"` | the prefab at the node's position, turn and scale (the node's mesh is a placeholder, not drawn) |
| `spawn: "player"` | a spawn point; find them with `level.spawnPoints(tag, out)`, in node order |
| a light (Blender lamp, `KHR_lights_punctual`) | a `DirectionalLight`, `PointLight` or `SpotLight` |
| a mesh | an entity drawing that node (`Model.node`), unless `hidden` is true |
| `Outline.width: 2.5` (any `Component.field`) | that component added and set; on a prefab node, a prefab override |
| other properties (`collider`, `trigger`, ...) | an entity with a `Transform`; the properties are in its `LevelNode` |
| nothing | nothing (its children are still read) |

Every entity gets a world `Transform` (nested nodes are flattened), a `LevelNode` with the node's properties, and
the node's name (`level.find(name)`, `world().findByName(name)`). `level.unload()` removes what the level made.

**Strict and lenient:** a strict loader (the default; use it in dev runs) collects every problem (unknown prefab,
component or field, a value of the wrong type, two nodes with one name), removes what it made and throws one
`LevelException` with them all. A lenient loader logs them, skips those properties and lists them in
`level.problems()`.

**Placement:** `load(world, id, matrix)` moves the whole level, for rooms placed on a grid.

**Light strength:** the loader takes the light intensity in the file as it is. Blender's watts do not match
Ember's numbers, so tune the exported value: `demo-viewer` uses 2.6 for the sun and 5 for the lamps (range 7 m).

`demo-viewer`'s room is written by `demos/demo-viewer/make_viewer.py`, which shows every kind of node, including
lamp posts made of nested nodes.

## 14. Budgets
The low-poly tier aims at 60 fps. `demo-viewer` (44 entities, dev build, overlay on) measured:

| Where | Average frame time | Render calls |
|---|---|---|
| Desktop, RTX 4070, vsync, 1280 x 720 | 5.5-5.8 ms (174-181 fps) | 54-55 |
| `ember-api23` emulator, 1920 x 1080 | 17.5 ms (57 fps) | 55 |
| The developer's phone, 2340 x 1080 | 16.7 ms (60 fps, vsync) | 55 |

The emulator's number depends on the host's GPU and is recorded, not enforced. Read your own game's numbers from the
overlay (F3) and the Frame panel; `renderer().renderCallsLastFrame()` gives the draw calls.

Things that cost: each model part is a draw call and an `Outline` adds one more; a shadow-casting sun draws the
scene again; each post effect is a full-screen pass; decals are one call for all of them.

## 15. Known limits
- Picking uses boxes, not triangles (section 12).
- Instanced models skip per-entity effects (section 10).
- Lights beyond the tier's slots are left out.
- Level entities are flat: the node hierarchy is not kept as `Transform` parents.
- Components of the `scene3d` package (`LevelNode`, `SpawnPoint`) are not in the component schema output yet.
- This chapter shows the low-poly look only; [chapter 10](10-semirealistic.md) has the semirealistic one.
