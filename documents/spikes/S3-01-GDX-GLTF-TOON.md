# S3-01 — gdx-gltf and cartoon shading on libGDX 1.14 and the API 23 emulator

- Time box: 3 days
- Phase: 0 → 1 (it decides the first Phase 1 rendering tasks)
- Related spec/ADR: ADR3-001 (libGDX with gdx-gltf), ADR3-004 (platforms, minSdk 23, OpenGL ES 3.0), ADR3-010
  (cartoon shading and inverted-hull outlines)
- Status: run 2026-12-03/04, on the developer's phone 2026-12-04 (download approved by the developer 2026-12-03);
  finding accepted by the developer 2026-12-04; the
  rendering design moved to a shader system (ADR3-011)

## Question
Can gdx-gltf 2.3.0 on libGDX 1.14.2 do the following, within budget, on desktop (OpenGL 3.3 core) and on the API 23
emulator (OpenGL ES 3.x)?
- load glTF models;
- host the cartoon shading and inverted-hull outlines of ADR3-010 through its shader provider, with one shadow map
  and skinning;
- survive an Android context loss.

Yes or no, with the numbers.

## The library
- **Version: gdx-gltf 2.3.0**, released 2026-02-05, the latest. Its changelog adds texture transforms to the depth
  shader since 2.2.1. Its POM declares libGDX 1.9.11 as the minimum; Gradle resolves that to our 1.14.2.
- **Where it comes from:** gdx-gltf is not on Maven Central. Its README installs it from **JitPack**
  (`https://jitpack.io`), which builds artifacts from the GitHub tag.
- **The download:** `com.github.mgsx-dev.gdx-gltf:gltf:2.3.0`, a 318 KB jar and its POM. The jar has no natives and
  no other dependencies besides libGDX, which we already have.
- **How it would be added:**
  - JitPack goes into `settings.gradle`, with a content filter, so it can serve `com.github.mgsx-dev.gdx-gltf` and
    nothing else.
  - The version goes into `gradle/libs.versions.toml`, used only by the spike module during the spike.
  - The register entry in `TECHNICAL_DECISIONS.md` is updated only once the finding is accepted.

## Approach
A module, `demos/spike-s3-01` (`core`, `desktop`, `android`), copied from `demo-empty`'s launchers. It was planned as
throwaway; on 2026-12-04 the developer asked to keep it in `demos/` (see "Consequences").
- **Models:** no downloaded sample models.
  - Static models are generated in code and exported to glTF by a small Python script in the spike folder: a crate,
    a low-poly rock and a capsule character.
  - The skinned model is a two-bone bending column, written by the same script with one animation.
- **Shading:**
  - A custom `ShaderProvider` that wraps gdx-gltf's PBR shader and replaces the lighting with cartoon bands (two to
    three steps).
  - An inverted-hull outline pass: the mesh drawn again, front faces culled, with the vertices pushed out along
    their normals in the vertex shader. That is two draw calls per outlined mesh, as ADR3-010 says.
  - Both use gdx-gltf's skinning and shadow-map shader chunks.
- **Scene:**
  - 50 outlined models (40 static, 10 skinned and animated);
  - 4 lights (1 directional with a shadow map, 3 point);
  - a ground plane and the orbiting camera of `demo-empty`.
- **Measured:**
  - the GL version line, the average frame time and render calls, on desktop and on `ember-api23` (started with
    `-gpu host -feature GLESDynamicVersion`);
  - context loss: home, then back, on the emulator. The scene must come back with no GL errors and no black models.
- **Success:**
  - it loads and runs on both platforms;
  - outlines and bands show on static and skinned models, and shadows work;
  - desktop holds 60 fps, and the emulator numbers are recorded (as in F3-009, they are not enforced);
  - the scene survives context loss.

## Out of scope
- The Ember3D rendering API (`ember.render` around gdx-gltf): Phase 1 specs.
- IBL, PBR materials beyond what the cartoon shader needs, post effects, decals, instancing.
- The Blender add-on. (Real phones were planned as the developer's check; one was measured on 2026-12-04.)

## Finding
- **Answer: yes, with four conditions** (see "Surprises"). gdx-gltf 2.3.0 runs on libGDX 1.14.2 on OpenGL 3.3 core and
  on OpenGL ES 3.1 (the API 23 and API 24 emulators) and OpenGL ES 3.2 (the developer's phone, at 60 fps). It loads glTF, including a skinned, animated model with
  `UNSIGNED_BYTE` joints. Its shaders take the cartoon bands, stepped shadows and an inverted-hull outline pass by
  patching their source. One shadow map, three point lights and skinning work in both passes.
- **Evidence:**
  - Screenshots in this folder: `S3-01-desktop.png` (1280 × 720), `S3-01-api23.png` and `S3-01-api23-resumed.png`
    (1920 × 1080, after home and back), `S3-01-phone.png` and `S3-01-phone-resumed.png` (2408 × 1080, the developer's
    phone, after home and back).
  - **Scene:** 50 outlined models (40 static, 10 skinned), a ground, 1 directional light with a 2048² shadow map, and
    3 point lights.
  - **Measured:** the average frame time after 2 s of warm-up, over about 10 s per variant. The variants switched in
    one run. Dev builds, LOW_POLY.

    | Variant (draw calls) | Desktop, RTX 4070, no vsync | `ember-api23` emulator | `ember-api24` emulator | Phone, Adreno 620, vsync |
    |---|---|---|---|---|
    | Full: shadow pass, colour, outlines (152) | 0.53 ms | 38.6 ms | 42.2 ms | 16.7–17.0 ms |
    | No outlines (102) | 0.46 ms | 27.1 ms | 27.0 ms | 15.9–16.7 ms |
    | No shadow map (101) | 0.44 ms | 25.8 ms | 25.9 ms | 16.7 ms |
    | Neither (51) | 0.37 ms | 25.5 ms | 16.7 ms | 16.7 ms |

    - With vsync on, the desktop holds the display rate (180 fps). The engine's CPU time is 0.39 ms per frame.
    - The emulator numbers are the second of two cycles each. The first cycle on API 24 ran right after boot and was
      about twice as slow.
    - On API 24 the cost is close to linear in draw calls, about 0.25 ms per call. That is the emulator's GL
      translation on the host CPU, not a phone GPU.
    - API 23 sits on the 25 ms floor its image already showed for the empty scene (F3-009).
    - **The phone** (2026-12-04): a vivo I2011 (Snapdragon 765G, Adreno 620, OpenGL ES 3.2), Android 13 (API 33),
      2408 × 1080. Debug build, the kept `demos/spike-s3-01`, re-created from the snippets below; its draw counts are
      2 higher than the table's (154 / 104 / 103 / 53), the same on desktop. Three cycles: every variant held
      60 fps, the vsync rate. The headroom under vsync is not measured: the debug overlay showed the engine's time per
      frame at 14.7–15.1 ms (max 27.8 ms), against 0.39 ms on desktop. That time includes the GL calls, so the
      driver may be waiting on the GPU there; a GPU timer or a run without vsync would tell.
    - The phone drops app output from logcat (`persist.sys.log.ctrl=no`, a vivo setting), so the spike also writes its
      result lines to `spike-results.txt` in its app storage, read with `adb shell run-as`.
  - **Loading:**
    - the 4 small `.gltf` files load in 30 ms on desktop, 13–18 ms on the emulator and 54 ms on the phone;
    - setting up the 51 scenes takes 49 ms, 146–166 ms and 385 ms;
    - the first frame compiles the shaders.
  - **Pause and resume** (home, then back) on `ember-api23` logged `Suspended` and `Resumed`. The scene came back
    with models, shadows and outlines, and logcat showed no GL errors. On the phone the scene also came back the same
    way and kept 60 fps (`S3-01-phone-resumed.png`); its log is not readable there, see above.
  - **The patch**, applied to `PBRShaderProvider.getDefaultFragmentShader()` and `getDefaultVertexShader()`:
    ```glsl
    // fragment (lights.glsl / pbr.fs.glsl)
    float toonBands(float x) { return x < 0.15 ? 0.25 : (x < 0.55 ? 0.6 : 1.0); }
    vec3 factor = color * toonBands(NdotL);                         // was: color * NdotL
    vec3 specContrib = F * step(0.6, G * D / (4.0 * NdotL * NdotV)); // hard highlight
    float shadows = mix(0.35, 1.0, step(0.5, getShadow()));          // stepped shadow
    // outline vertex shader (pbr.vs.glsl), before v_position: push out along the skinned world normal
    vec3 o_normal = normalize((u_worldTrans * skinning * vec4(a_normal, 0.0)).xyz);
    pos.xyz += o_normal * (0.035 * length(u_cameraPosition.xyz - pos.xyz) / 10.0);
    ```
    The outline shader is a `PBRShader` subclass whose `bindMaterial` culls front faces, with a flat-colour fragment
    shader. Each patch fails loudly when its anchor text is missing from a new gdx-gltf version.
- **Surprises:**
  1. **A `GLTFLoader` cannot be reused.** Loading four files with one loader corrupted the earlier models. A static
     crate later failed with `NullPointerException ... part.invBoneBindTransforms.keys[i] is null` in
     `Node.calculateBoneTransforms`. One loader per file fixes it.
  2. **The desktop GLSL version must be set.** gdx-gltf's default for GL 3 is `#version 130`. The spike set
     `#version 330` (desktop core profile) and `#version 300 es` (Android) in `PBRShaderConfig.glslVersion`. The
     default was not tried; core profiles on macOS reject 130.
  3. **Inverted hulls break on hard edges.** With flat (split) normals, the hull opens at every corner, so crates
     and prisms show partial outlines. Smooth-shaded and organic shapes outline cleanly. Hard-edged low-poly models
     need outline normals averaged per position: baked into a second attribute at import or export (the Blender
     add-on), or computed when the model loads.
  4. **Draw calls are the emulator's cost.** Outlines double the colour draws, and the shadow pass adds one draw per
     caster. At about 0.25 ms per call on the emulator, instancing and batching static props matter early.
  5. **Smaller items:**
     - shadow acne (stripes on lit faces) needs bias tuning;
     - an outline fragment shader must declare its precision before any `out` on ES;
     - the outline pass needs an `Environment`, even an empty one;
     - the spike set `ShaderProgram.pedantic = false` up front, and did not test without it.

## Consequences
- **Register:** add gdx-gltf 2.3.0 from JitPack to the register in `TECHNICAL_DECISIONS.md`, and note in ADR3-001
  that it comes from JitPack through an exclusive repository filter. (Done 2026-12-04, after the developer
  accepted the finding.)
- **Phase 1 rendering specs:**
  - cartoon shading by patching or vendoring gdx-gltf's PBR shaders, as above;
  - an outline pass reusing its vertex shader;
  - a GLSL version per platform;
  - one `GLTFLoader` per model in `ember.assets`;
  - outline normals for hard-edged models;
  - budgets counted in draw calls.
- **Still open:**
  - a forced GL context loss: home and back may not have lost the context, because libGDX keeps it when it can;
  - the frame-time headroom on the phone under vsync, and phones without OpenGL ES 3;
  - the default `#version 130` on a core profile.
- **Kept as a demo** (developer's request, 2026-12-04): `demos/spike-s3-01` stays in `settings.gradle`, with its
  generator `make_models.py` and the generated models in `core/assets/models`. The Android API check also lints
  it (`implementation libs.gdx.gltf` in `tools/android-api-check`). It is spike code: Phase 1's rendering API
  replaces it rather than building on it. Run it with `gradlew :demos:spike-s3-01:desktop:run`.
