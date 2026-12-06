# F3-011 — Shaders and materials

- Status: Implemented 2026-12-04 (approved with Q1-Q4 as proposed, then under the developer's standing approval of
  2026-12-04); checked on desktop and the developer's phone
- Phase: 1
- Module / package: `ember-core` (`ember.render`, `ember.assets`, `ember.data`); `tools/asset-tools`
- Depends on: F3-010 (models and the world pass), ADR3-011 (shader system), ADR3-010 (cartoon shading, amended),
  S3-01 (the patches that worked)
- Tasks: I3-110 (shader system core) and I3-120 (materials and shading models). One spec, because a shader is
  only usable through a material.

## Goal
Any look is a shader asset plus a material, with no engine patching. A game picks a built-in shading model (`PBR`,
`TOON`, `UNLIT`, `EMISSIVE`) or writes its own GLSL, which includes the engine's chunks for lights, shadows, skinning
and fog. Materials set the parameters and render state, and come from files, from glTF or from Java. Per-entity
overrides cover things like a hit-flash colour or a dissolve amount. Everything reloads while a dev run is open.

## Scope
### Shaders (I3-110)
- **Shader asset** (`*.shader.json`, manifest type `shader`, see Q1). It declares:
  - the vertex and fragment GLSL files;
  - its parameters (name, type, default);
  - its features (`lit`, `skinned`, `instanced`, `shadowed`, `fog`, `transparent`);
  - its tiers and its fallback shader.
- **GLSL files** (manifest type `glsl`, see Q1) are written once, without a `#version` line. The engine adds the
  version line per platform (`Glsl`, F3-010) and the compatibility defines (`in`/`out`, `texture`, `out_FragColor`),
  so the same file compiles on GL 3.3 core and ES 3.0.
- **The chunk library,** `#include "ember/<chunk>.glsl"`, shipped in `ember-core` as classpath resources:
  - `common` (constants, `saturate`, the compatibility layer), `transform` (model, view, projection, normal matrix),
    `skinning`, `morph`, `instancing` (a hook until I3-180);
  - `lights` (directional, point, spot; the light loops), `shadows` (one shadow map, PCF of 1 or 4 taps), `fog`;
  - `pbr` (gdx-gltf's metal-rough BRDF), `toon` (ramp bands, hard highlight, rim, stepped shadow);
  - `noise` (value and gradient noise), `uv` (scrolling, flipbook), `screen` (screen position, linear depth).

  They start as gdx-gltf 2.3.0's GLSL, vendored and split up, with Apache 2.0 attribution in each file and in
  `ember-core/src/main/resources/ember/shaders/NOTICE`.
- **Includes** resolve from the engine's chunks (`ember/...`) and from the game's `glsl` assets (by ID). Each file is
  included once, a cycle is an error, and compile errors are mapped back to the right file and line.
- **Variants:** each shader compiles per feature set a renderable needs: skinned or not, the bone count, the light
  counts, shadows, fog, vertex colours, textures present. The defines are built from the renderable, as gdx-gltf
  does. Compiled variants are cached, and a scene can compile its variants ahead of the first frame
  (`warmUp`, Q3).
- **Uniforms:** the Java side reuses gdx-gltf's `PBRShader` for the standard uniforms (matrices, bones, lights,
  shadow map, fog, textures of glTF materials). On top of it:
  - **built-ins:** `u_time` (seconds, wrapped every hour), `u_deltaTime`, `u_screenSize`, `u_cameraPosition`,
    `u_cameraNearFar`;
  - **declared parameters:** from the material and the entity's override, set by name, with no allocation.
- **Errors:**
  - a compile or link error logs the shader ID, the variant's defines, and the file and line for each driver
    message;
  - dev runs draw the error shader (magenta and black checks);
  - release builds use the shader's `fallback`, or `ember.unlit` if it has none.
- **Hot reload (dev runs):** changing a GLSL file or a shader asset recompiles every variant that uses it on the next
  frame. A failed compile keeps the old variant and logs the error.
- **Context loss:** shader programs are libGDX-managed and recompile when the context returns. The variant cache keys
  survive.

### Materials (I3-120)
- **Material asset** (`*.material.json`, manifest type `material`, already reserved by F-035): a shader ID, parameter
  values (numbers, vectors, colours, texture asset IDs), and render state:
  - `blend`: `opaque` / `alpha` / `additive` / `multiply`;
  - `cull`: `back` / `front` / `none`;
  - `depthTest`, `depthWrite`;
  - `queue`: order within opaque or transparent objects.
- **Built-in shading models,** shipped with the engine under reserved IDs that need no manifest entry:
  - **`ember.pbr`:** gdx-gltf's metal-rough PBR, the same look as I3-100.
  - **`ember.toon`** (ADR3-010):
    - diffuse bands from a ramp texture (default: 3 bands) or a band count;
    - a hard highlight with size and strength, and a rim light with colour, width and strength;
    - a stepped shadow with its darkness;
    - the base colour texture and vertex colours.
  - **`ember.unlit`:** base colour and texture, with optional vertex colours; no lights.
  - **`ember.emissive`:** like `ember.pbr` or `ember.toon` (a parameter picks), plus an emission colour, texture and
    strength. The glow post effect (I3-140) reads it.
- **Which material a model part uses,** in this order:
  1. the entity's `Model.material`, if set, for every part;
  2. a glTF material's `extras` `{ "ember": { "material": "material.crate" } }`;
  3. a manifest material named `material.<glTF material name>`;
  4. otherwise the glTF material's own values (colour, textures, metal, roughness), drawn with the game's default
     shader (`EngineConfig.defaultShader`, default `ember.pbr`).
- **Per-entity overrides:** a `MaterialParams` component sets parameter values for one entity on top of its
  materials, for example a hit flash or a dissolve amount. It does not copy the material, and steady use does not
  allocate.
- **Materials from Java:** `renderer.materials().create(shaderId)` makes a material owned by the game (it disposes
  it). `renderer.materials().get(id)` returns the shared material of an asset.

### Tooling
- **Asset tool:**
  - `.vert`, `.frag` and `.glsl` files become `glsl` entries (`glsl.<file>`);
  - `*.shader.json` files become `shader` entries (`shader.<name>`);
  - `*.material.json` files stay `material` entries (`material.<name>`).
- **Dev tools:** the inspector shows `Model` and `MaterialParams` like other components. The shader panel is
  I3-200.

## Non-goals
- Light components, shadow settings and fog settings (I3-130). This spec only provides the chunks, which the
  placeholder light of F3-010 feeds until then.
- Post effects and the frame graph (I3-140); outlines (I3-150); the effects library (I3-160).
- Image-based lighting, reflections, refraction and transmission (Phase 10); a node-based shader graph (Phase 11).
- Compute, geometry and tessellation shaders (not in ES 3.0).

## User-facing behaviour
- **Cartoon look:** a game sets `config.defaultShader = "ember.toon"` and every model is drawn in cartoon bands
  with a rim light, without changing its glTF files.
- **A custom shader:** a game adds `water.shader.json`, `water.vert`, `water.frag` and `water.material.json` to its
  assets, runs the asset tool, and sets `Model.material = "material.water"` on the water plane. Editing
  `water.frag` in a dev run updates the water within a second. A typo shows the error shader and a log line such as
  `glsl.water.frag:23: 'wavez' : undeclared identifier`.
- **A hit flash:** `world.get(enemy, MaterialParams.class).set("flash", 1f)`, then fade it in a system.
- **On a phone,** a shader that does not support `LOW_POLY` uses its fallback, with one log line at load.

## API sketch
```java
package dev.ember3d.render;

/** Per-entity parameter values on top of the entity's materials (a hit flash, a dissolve amount). Component. */
@PublicApi
public final class MaterialParams {
    public MaterialParams set(String name, float value);
    public MaterialParams set(String name, float x, float y);
    public MaterialParams set(String name, float x, float y, float z);
    public MaterialParams set(String name, float x, float y, float z, float w);
    public MaterialParams set(String name, Color color);
    /** A texture by asset ID; resolved when drawn. */
    public MaterialParams setTexture(String name, String textureId);
    public float getFloat(String name);                       // 0 if unset
    public Color getColor(String name, Color out);
    public boolean has(String name);
    public MaterialParams remove(String name);
    public MaterialParams clear();
}

/** A shader plus parameter values and render state. Shared when it comes from an asset. */
@PublicApi
public final class Material {
    public String id();                 // the asset ID, or null for one made in code
    public String shader();
    public Material set(String name, float value);            // and the same overloads as MaterialParams
    public Material set(String name, Color color);
    public Material setTexture(String name, String textureId);
    public float getFloat(String name);
    public Color getColor(String name, Color out);
    public Material setBlend(Blend blend);  public Blend blend();
    public Material setCull(Cull cull);     public Cull cull();
    public Material setDepthTest(boolean on); public Material setDepthWrite(boolean on);
    public Material setQueue(int queue);
    public enum Blend { OPAQUE, ALPHA, ADDITIVE, MULTIPLY }
    public enum Cull { BACK, FRONT, NONE }
}

/** Materials and shaders, from {@code renderer.materials()}. */
@PublicApi
public interface Materials {
    /** The shared material of a "material" asset (its group must be loaded). Changes affect every user. */
    Material get(String materialId);
    /** A new material for this shader with its defaults; the caller owns it and calls destroy(). */
    Material create(String shaderId);
    void destroy(Material material);
    /** Compiles the variants this world's models need now, instead of on their first frame (cost: one compile each). */
    void warmUp(World world);
}

// Renderer gains:   Materials materials();
// Model gains:      public String material;   // optional: one material ID for every part of the model
// EngineConfig gains: public String defaultShader = "ember.pbr";
```
- **Shader asset** (`assets/shaders/water.shader.json`):
  ```json
  { "version": 1,
    "vertex": "glsl.water.vert", "fragment": "glsl.water.frag",
    "features": ["lit", "shadowed", "fog"],
    "params": {
      "shallow": { "type": "color", "default": "#5fd3e8" },
      "deep":    { "type": "color", "default": "#1b4f8a" },
      "waveSpeed": { "type": "float", "default": 0.6 },
      "normals": { "type": "texture", "default": "tex.water_normals" } },
    "tiers": ["LOW_POLY", "SEMIREALISTIC"],
    "fallback": "ember.unlit" }
  ```
  Parameter types: `float`, `vec2`, `vec3`, `vec4`, `color`, `int`, `bool`, `texture`. Each becomes a uniform
  `u_<name>`, declared by the engine. (A `u_<name>Transform` for textures is not implemented; see Implementation
  notes.)
- **Material asset** (`assets/materials/water.material.json`):
  ```json
  { "version": 1, "shader": "shader.water",
    "params": { "waveSpeed": 0.8 },
    "blend": "alpha", "cull": "none", "depthWrite": false, "queue": 0 }
  ```
- **A custom fragment shader** (the demo's water, shortened). The engine header declares the parameter uniforms
  and the compatibility layer; the chunks declare the varyings (`v_position`, `v_normal`, `v_texCoord0`) and their
  helpers:
  ```glsl
  #include "ember/lights.glsl"     // ember_diffuseLight(n), material and environment uniforms, varyings
  #include "ember/output.glsl"     // ember_writeColor(color, baseColor): gamma, fog, blending, clipping
  #include "glsl.waves.glsl"       // the game's own include
  void main() {
      float h = waves(v_position.xz * u_waveScale);
      vec3 colour = mix(u_deep.rgb, u_shallow.rgb, smoothstep(-0.15, 0.25, h));
      ember_writeColor(colour * ember_diffuseLight(getNormal()), vec4(colour, u_alpha));
  }
  ```
  The chunks' functions carry an `ember_` prefix, except the vendored gdx-gltf helpers (`getNormal`,
  `getBaseColor`, ...). A parameter may not take the name of an engine uniform (`opacity`, `time`, ...): the file
  fails to load with that problem.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:**
  - a cartoon look is one line, `config.defaultShader = "ember.toon"`;
  - a custom look is files plus `model.material = "material.water"`;
  - code-made materials and overrides are optional.
- **Names:** `Material`, `shader`, `params`, `blend`, `cull`, `queue` and `uniform` are the words of Unity, Godot and
  libGDX; `set`/`get` for values; `create`/`destroy` for owned materials (`CODING_GUIDELINES.md`).
- **Units and conventions:**
  - colours are libGDX `Color` and `#RRGGBB[AA]` in data;
  - `u_time` is in seconds;
  - angles in shader parameters are in degrees, converted by the shader (stated per built-in);
  - world-space lighting, Y up.
- **Per-frame calls:** `MaterialParams.set/get` and `Material.set/get` on existing names do not allocate. The
  first `set` of a new name allocates its slot. Uniform binding uses cached locations.
- **Cost:**
  - `warmUp` compiles (milliseconds per variant);
  - `create` allocates;
  - `get` is a lookup that is cached per frame.
- **Internal state:** materials hand out no arrays. Setters mark parameters dirty, and the renderer reads them.
  Shared asset materials are documented as shared.
- **Misuse:**
  - unknown parameter: "Material 'material.water' (shader 'shader.water') has no parameter 'waveSped'; parameters:
    shallow, deep, waveSpeed, normals";
  - wrong type: "parameter 'deep' of shader 'shader.water' is a color; set(name, Color) or set(name, r, g, b, a)";
  - unknown shader: closest IDs, as for assets;
  - destroying a shared material: "material.water is an asset material; only materials from create() are
    destroyed".

## Data model
- **Shader asset:** version, vertex, fragment, features (set), params (ordered: name → type, default), tiers,
  fallback. Validated at load, with every problem reported as manifest problems are.
- **Material asset:** version, shader, params (name → value of the declared type), blend, cull, depthTest,
  depthWrite, queue.
- **`MaterialParams` component:** a small ordered table of name → (type, four floats, or a texture ID). In prefab
  JSON it is `"MaterialParams": { "flash": 0, "tint": "#ffffff" }`, with the type taken from the shader at draw.
  This needs a new field kind in `ember.data`; see Q2.
- **`Model.material`:** an optional string (material ID).
- **Engine state, not saved:** compiled variants by shader ID and defines, resolved materials per model part, and
  uniform locations.

## Dependencies
- libGDX (`ShaderProgram`, `g3d`), gdx-gltf 2.3.0 (`PBRShader`, `PBRShaderProvider`, its attributes); both in the
  register.
- gdx-gltf's GLSL is vendored under Apache 2.0, with attribution. This adds no new dependency.
- Engine: `ember.assets` (new manifest type, reload events), `ember.data` (component kinds), `ember.ecs`.

## Lifecycle/resource ownership
- **Shader and material assets** belong to `Assets` and their groups. Unloading a group drops the variants of its
  shaders at the end of the frame.
- **Code-made materials** belong to the game: `create` / `destroy`, and the scene's exit destroys any left (with a
  dev warning).
- **Compiled variants** belong to the world pass's shader provider and are disposed with the renderer. libGDX manages
  the programs across context loss.

## Error handling
- **Load:** invalid shader and material files fail their group's load with `AssetLoadException`. Every problem is
  listed with file and field; unknown keys and type mismatches are errors.
- **Compile and link:** see "Scope". An error never crashes a release build. In dev runs the error shader marks the
  object.
- **Draw:** an unknown material or shader ID on a `Model` follows F3-010's rules: dev throws, release logs once and
  skips.
- **Tier:** a shader without the current tier uses its fallback, logged once at load.

## Performance considerations
- **Variant compile cost:** at most one compile per variant, cached. `warmUp` moves it to load time. The first
  frame of a new variant is logged in dev runs, with its compile time.
- **Per draw:** a shader switch only when the variant changes, since the world pass sorts by shader, then material.
  Uniform uploads only for values that changed since that program last drew.
- **Budgets:**
  - `demo-shaders` with the 51 S3-01 models drawn by `ember.toon` holds 60 fps on the developer's phone;
  - desktop keeps under 1 ms of render CPU;
  - the variant cache stays under 32 programs for the demo.
- **Allocation test:** the world pass with materials and `MaterialParams` changing every frame allocates nothing
  after warm-up (the engine's loop; gdx-gltf internals as in F3-010).

## Worked example
```java
// Cartoon look for the whole game
EngineConfig config = new EngineConfig();
config.defaultShader = "ember.toon";

// A water plane with a game-written shader
int water = world().create();
world().add(water, new Transform());
Model model = world().add(water, new Model("model.plane"));
model.material = "material.water";

// A hit flash: set once, fade in a system
world().add(enemy, new MaterialParams()).set("flash", 1f);
// in a system's process():
MaterialParams p = world().get(entity, MaterialParams.class);
p.set("flash", Math.max(0f, p.getFloat("flash") - delta * 4f));
```

## Acceptance criteria
1. **Built-ins:** `ember.pbr` draws the F3-010 scene the same as before. `ember.toon` draws it with bands, a hard
   highlight, a rim and stepped shadows. `ember.unlit` and `ember.emissive` draw as specified. Each is checked on
   desktop and the developer's phone.
2. **Custom shader:** a game-written shader in `demo-shaders` (water) compiles on GL 3.3 core and ES 3.x from one
   GLSL source, using `#include` chunks, with lights, fog and skinning where used.
3. **Material selection:** materials come from asset files, glTF `extras`, glTF material names and Java, in the
   order above. Render state (blend, cull, depth) takes effect.
4. **Overrides:** `MaterialParams` changes one entity's look without affecting others with the same material.
5. **Errors:**
   - compile errors name the file and line;
   - dev runs show the error shader;
   - release builds use the fallback;
   - invalid shader and material files list all their problems.
6. **Hot reload** of GLSL, shader and material files in a dev run.
7. **Tiers:** a shader without `LOW_POLY` uses its fallback on that tier.
8. **No allocation:** the world pass with changing overrides allocates nothing per frame after warm-up.
9. **Build:** the offline build passes, including the architecture rules (gdx-gltf stays internal; `Material`,
   `Materials` and `MaterialParams` expose no gdx-gltf or libGDX `g3d` types) and the Android API check.

## Tests
- **Unit:**
  - shader and material file parsing and validation (all problems listed);
  - include resolution: order, include-once, cycles, missing chunk, line mapping of a driver error;
  - variant keys from features;
  - parameter types and the misuse messages;
  - `MaterialParams` set/get/remove and its no-allocation steady state;
  - material selection order.
- **GLSL portability, headless:**
  - every built-in and demo shader is assembled (includes, version, defines) for both platforms;
  - the result passes the GLSL ES reserved-word test (`TEST_PLAN.md`);
  - where a GLSL reference compiler is available on the build machine, it compiles too. That compiler would be a
    new tool, so it is optional; see Q4.
- **Integration, headless:**
  - prefab `MaterialParams` and `Model.material`;
  - hot reload marks variants stale;
  - context-loss bookkeeping (cache keys kept, programs re-created).
- **Manual:** `demo-shaders` shows each built-in and the water on desktop and the developer's phone, with
  screenshots in the spec; plus a hot reload check and the error shader.

## Implementation notes
- **Engine side:** `render.internal.EmberShaderProvider` (extends gdx-gltf's `PBRShaderProvider`) compiles one
  `EmberShader` (extends `PBRShader`) per shader and variant. `GlslAssembler` adds the engine header and resolves
  includes, keeping a line map so driver messages name `file:line`. `MaterialLibrary` implements `Materials`, reads
  the built-in shader files from the classpath (`ember/shaders/*.shader.json`) and resolves the tier fallback chain.
  The world pass picks a material per model part in the specified order and applies render state as libGDX
  attributes.
- **Chunks:** `ember-core/src/main/resources/ember/shaders`. The PBR, light, shadow, IBL and skinning parts are
  vendored from gdx-gltf 2.3.0 (Apache 2.0; `NOTICE` in that folder) and split into chunks with hooks
  (`EMBER_DIFFUSE_TERM`, `EMBER_SPECULAR_TERM`, `EMBER_SHADOW_TERM`). The cartoon shader is these hooks plus a rim
  light, not a patch. An `output.glsl` chunk (`ember_writeColor`) was added so custom shaders get gamma, fog,
  blending and clipping in one call.
- **Data:** the `params` component kind (`ParamsData`); `MaterialParams` is registered after `Model`.
- **Checked (2026-12-04), desktop (RTX 4070, GL 3.3 core), `demo-shaders` dev run:**
  - every built-in and the demo's water shader compile; 52 entities, 52 draw calls, 181 fps with vsync, engine
    0.1 ms (`F3-011-desktop.png`). Toon is the demo's default shader; the rings show `ember.emissive` with a
    `MaterialParams` hit flash, `ember.pbr` and `ember.unlit`; the columns pulse through per-entity overrides;
  - hot reload: changing `water.material.json` recoloured the water (`F3-011-desktop-reload.png`); a typo in
    `water.frag` logged `glsl.water.frag:12: 0(1199) : error C1503: undefined variable "wavez"` and showed the
    error shader (`F3-011-desktop-error-shader.png`); restoring the file recompiled the water;
  - a parameter named `opacity` clashed with gdx-gltf's `u_opacity` on the first GPU run. Shader files now reject
    parameter names of engine uniforms when they load, and a test keeps that list in step with the chunks.
  - `ember_diffuseLight` first returned the raw light, three times brighter than the built-ins; it now divides the
    lights by pi as gdx-gltf's PBR does (ambient as is).
- **Checked (2026-12-04), the developer's phone (Adreno 620, OpenGL ES 3.2), `demo-shaders` debug build:** every
  built-in and the water shader compile from the same GLSL as desktop, with no changes; 52 draw calls at 60 fps,
  engine 15.5 ms, the same as F3-010 (waiting on vsync) (`F3-011-phone.png`); back after home and back
  (`F3-011-phone-resumed.png`).
- **Not checked:** release-build fallback on a real compile failure (covered by unit tests only); a forced context loss; the API 23
  emulator.
- **Deviations:**
  - the toon shader has a band count and softness, but no ramp texture;
  - textures get no `u_<name>Transform` uniform;
  - every parameter uniform is set on every draw (no change tracking); the allocation test still passes;
  - materials from `create()` are not destroyed at scene exit (they hold no GL objects), and nothing attaches them
    to a `Model` yet: `Model.material` takes an asset ID. This is a gap in the spec, recorded as a follow-up;
  - the zero-allocation test covers the per-entity material resolution (`WorldPass.parts`) headless, not a GL
    frame;
  - reloading any shader, GLSL or material file recompiles every shader (simple and fast enough at this size).

## Risks/open questions
- **Q1 — manifest type names.** Ember2D's carried-over types are `shader` (GLSL text) and `material` (JSON); nothing
  uses them yet.
  - **Proposed:** rename the GLSL type to `glsl` and use `shader` for the new `*.shader.json` files, since game
    developers call that "a shader".
  - **Alternative:** keep `shader` for GLSL and name the new type `shaderdef`.
- **Q2 — `MaterialParams` in prefabs:** a component whose fields are a name → value table needs a new `ember.data`
  field kind (`params`).
  - **Proposed:** add it, with the value types checked against the shader when the entity is drawn.
  - **Alternative:** Java-only overrides; prefabs then set only `Model.material`.
- **Q3 — `warmUp`:** explicit, as proposed, or automatic when a scene enters. Automatic costs a few hundred
  milliseconds at scene start on the phone, and explicit lets loading screens show it.
- **Q4 — a GLSL compiler in tests:** glslang (`glslangValidator`, BSD-3) would catch ES errors in the build without a
  phone. It is a new tool, so it needs the developer's approval and a download.
  - **Proposed:** not now. Compile on desktop and the phone in the demo instead.
- **gdx-gltf coupling:** the Java side still uses `PBRShader` for its uniform setters. A gdx-gltf upgrade must keep
  those uniform names, which the vendored chunks use. The vendored GLSL is pinned to 2.3.0.
- **Driver differences:** Adreno, Mali and PowerVR treat precision and loops differently. The chunks use `highp`
  where the S3-01 shaders did, and the developer's phone is the reference until more devices are tried.
