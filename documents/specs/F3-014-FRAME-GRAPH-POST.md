# F3-014 — Frame passes, render targets and post effects

- Status: Implemented 2026-12-04 (approved under the developer's standing approval of 2026-12-04; Q1-Q3 as
  proposed); checked on desktop and on the phone
- Phase: 1
- Module / package: `ember-core` (`ember.render`, `ember.assets`)
- Depends on: F3-010 (world pass), F3-011 (shader files, GLSL assembly, parameters), F3-013 (shadow pass), ADR3-011 §4
  (frame graph, render targets, post effects) and §7 (tiers, phone budgets)
- Tasks: I3-140

## Goal
A game adds full-screen effects to its picture with one line each: `renderer.postEffects().add("ember.glow")`. Post
effects are shader assets like material shaders, so a game writes its own with a fragment shader and a JSON file. The
frame becomes a fixed list of named passes (shadow, world, post, UI) whose render targets are created only when a pass
needs them, so a game without post effects pays nothing.

## Scope
- **Named passes.** Each frame runs, in order:
  1. `shadow`: the shadow map of F3-013;
  2. `world`: the models, into the window or, when post effects are on, into the scene target;
  3. `post`: the post effect chain, the last enabled effect writing to the window;
  4. `ui`: the UI, the transition and the debug overlay, always on the window and never post-processed.
  The outline pass (I3-150) slots in after `world`; depth and normal pre-passes come with the effects that need them.
  The pass list is internal (an enum the renderer and tests use); it is not public API yet (Q1).
- **Render targets on demand** (internal `RenderTargets`):
  - the scene target: RGBA8 colour plus a 24-bit depth texture, window-sized; created when the first enabled effect
    is drawn;
  - two window-sized ping-pong colour targets, created only when two or more effects are enabled;
  - smaller targets that an effect asks for (glow's blur targets);
  - re-created when the window size changes; libGDX re-creates frame buffers after an Android context loss
    (managed frame buffers), and the renderer re-creates the ones whose size changed while paused;
  - disposed with the renderer; a target unused for 120 frames is disposed (switching effects off frees memory).
- **Post effect shaders** are shader files (`*.shader.json`) with the new feature `post`:
  - `vertex` names the full-screen vertex stage, normally `ember/post.vert` (a game may write its own);
  - the fragment stage reads `v_uv` (0-1, bottom left), `u_source` (the picture so far), `u_depth` (the scene depth
    texture), `u_texelSize` (1 / source size in pixels) and the built-ins of F3-011 (`u_time`, `u_screenSize`,
    `u_cameraNearFar`, ...); it writes `out_FragColor`;
  - the chunk `ember/post.glsl` gives `ember_sceneDistance(uv)`: the world distance stored in the depth texture;
  - `post` cannot be combined with other features; a material cannot use a post shader and a post effect cannot use
    a material shader (both fail with a message naming the other API);
  - parameters, tiers, fallbacks, includes, hot reload and error mapping work as for material shaders (F3-011).
- **The chain** (`renderer.postEffects()`, public `PostEffects` and `PostEffect`):
  - add, insert, remove, clear, find; effects run in list order; a disabled effect is skipped;
  - each effect has its own parameter values, set like a material's (`set`, `setTexture`, `getFloat`, `getColor`);
  - the same shader may appear twice (two vignettes) with different values;
  - the chain belongs to the renderer, not a scene, like `Lighting`; `clear()` in `Scene.enter` starts fresh.
- **Built-in post effects** (both tiers):
  - `ember.glow` (bloom): pixels brighter than a threshold (with a soft knee) are blurred at a quarter of the window
    size (half on `SEMIREALISTIC`) with two rounds of separable Gaussian passes (the second at twice the radius) and
    added back; emissive materials glow. The
    bright and blur steps are internal engine passes the chain runs before the shader's combine step;
  - `ember.pixelate`: blocks of `pixelSize` window pixels, each the colour at its centre (the same picture as a
    low-resolution target with a nearest-neighbour upscale, in one pass); optional `colorLevels` posterisation and a
    palette texture (`paletteSize` colours in a row) to snap to;
  - `ember.grade`: exposure, contrast, saturation, tint, and an optional 256×16 lookup texture (16 slices of 16×16,
    blue selects the slice) blended by `lutStrength`;
  - `ember.vignette`: darkens towards the corners (`color`, `strength`, `radius`, `softness`);
  - `ember.fade`: blends the picture into `color` by `amount` (scene transitions, death screens).
- **Errors:** a post shader that fails to compile logs its file and line once. Dev runs draw the effect as a
  magenta-striped copy of its input (the error look of F3-011); release builds skip it.
- **Demo:** `demo-shaders` shows presets of the effects, changing every 6 seconds until the player presses
  something; keys 1-6 switch single effects and space or a tap moves to the next preset. One custom post effect is
  written in the demo (scanlines with a barrel curve, `shader.scanlines`). (Changed 2026-12-04: the scanlines are in no preset,
  only on key 6, and their brightness flicker is a parameter `flicker`, default 0.)

## Non-goals
- Screen-space edges (I3-150, F3-015) and the depth and normal pre-passes they need.
- HDR targets: the scene target is RGBA8 on both tiers, so glow works on LDR colours (Q2).
- MSAA for the scene target: the window has no MSAA today (`DesktopGraphics` asks for 0 samples).
- Post-processing the UI, per-camera chains, split screen.
- The shader panel that switches effects in the dev tools (I3-200).

## User-facing behaviour
- Without post effects, nothing changes: no target is created and the world draws straight to the window.
- `renderer.postEffects().add("ember.glow")` makes emissive and bright parts glow from the next frame; the first frame
  with an effect compiles its shader and creates its targets (milliseconds, logged in dev runs).
- `effect.enabled = false` skips an effect without losing its values; when every effect is off, the world again draws
  straight to the window.
- Editing a post shader's GLSL in a dev run recompiles it in place; a typo shows the error look and logs
  `"shaders/scanlines.frag:12: ..."`.

## API sketch
```java
/** The post effect chain, from renderer.postEffects(); runs in list order after the world pass. */
@PublicApi
public interface PostEffects {
    /** Adds an effect of a post shader (built-in "ember.glow", ... or a shader asset) at the end. */
    PostEffect add(String shaderId);

    /** Adds an effect at {@code index} (0 = first). */
    PostEffect insert(int index, String shaderId);

    /** Removes an effect; returns whether it was in the chain. */
    boolean remove(PostEffect effect);

    /** Removes every effect. */
    void clear();

    int size();

    PostEffect get(int index);

    /** The first effect of this shader, or null. */
    PostEffect find(String shaderId);
}

/** One effect of the chain: a post shader and its parameter values. Setting a value does not allocate. */
@PublicApi
public final class PostEffect {
    /** Whether the chain runs it. */
    public boolean enabled = true;

    public String shader();

    public PostEffect set(String name, float value);
    public PostEffect set(String name, float x, float y);
    public PostEffect set(String name, float x, float y, float z);
    public PostEffect set(String name, float x, float y, float z, float w);
    public PostEffect set(String name, Color color);
    public PostEffect setTexture(String name, String textureId);

    public float getFloat(String name);
    public Color getColor(String name, Color out);
    public String getTexture(String name);
    /** Whether this effect sets the value itself (not the shader's default). */
    public boolean has(String name);
}

// Renderer gains:   PostEffects postEffects();
```

A post shader file:

```json
{
  "version": 1,
  "vertex": "ember/post.vert",
  "fragment": "shaders/scanlines.frag",
  "features": ["post"],
  "params": { "lineCount": { "type": "float", "default": 240 }, "darkness": { "type": "float", "default": 0.25 } }
}
```

```glsl
// shaders/scanlines.frag
varying vec2 v_uv;
void main()
{
	vec3 c = texture(u_source, v_uv).rgb;
	float line = step(0.5, fract(v_uv.y * u_lineCount));
	out_FragColor = vec4(c * (1.0 - u_darkness * line), 1.0);
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** `renderer.postEffects().add("ember.vignette")`; tuning is `.set("strength", 0.5f)`.
- **Names:** post effects, glow, pixelate, grade, vignette, fade: the common terms (Unity's post-processing stack,
  Godot's environment). "Glow" over "bloom" follows ADR3-011 and the emissive material's wording.
- **Units and conventions:** `pixelSize` in window pixels; colours linear 0-1; `amount`, `strength` 0-1; UVs 0-1 from
  the bottom left, as OpenGL.
- **Per-frame calls:** none needed; the chain is read every frame. Running the chain allocates nothing after warm-up.
- **Cost:** each enabled effect is one full-screen draw (glow: six, five of them at a quarter size); the scene target
  costs one window-sized colour and depth buffer. Documented on `PostEffects`.
- **Internal state:** shader programs, targets and the full-screen triangle stay internal; `PostEffect` is values only.
- **Misuse:**
  - an unknown shader: `"Unknown built-in shader 'ember.blom'; built-in shaders: ..."` or the asset's closest IDs;
  - a material shader: `"Shader 'ember.toon' is not a post effect (its features lack \"post\"); use it in a
    material"`; a post shader in a material: `"Shader 'ember.glow' is a post effect; add it with
    renderer.postEffects().add(\"ember.glow\")"`;
  - an unknown parameter or a wrong type: as for materials (`"PostEffect 'ember.vignette' has no parameter 'size';
    parameters: color, strength, radius, softness"`);
  - `remove` of an effect not in the chain returns false; an effect removed from the chain still holds its values;
    `get` out of range throws `IndexOutOfBoundsException` naming the size.

## Data model
- Shader file: the feature list gains `post`. Engine uniforms gain `source`, `depth`, `texelSize` and `glow` (a
  parameter may not take these names).
- Built-in files: `ember/shaders/{glow,pixelate,grade,vignette,fade}.shader.json` with their `.frag` files, plus
  `post.vert`, `post.glsl`, `glow_bright.frag`, `blur.frag` and `post_error.frag` (internal steps).
- Engine state, not saved: the chain, compiled programs per effect shader, render targets, the full-screen triangle.

## Dependencies
- libGDX `FrameBuffer`/`GLFrameBuffer.FrameBufferBuilder` (depth texture attachment), `ShaderProgram`, `Mesh`.
- gdx-gltf's `SceneManager.renderShadows()` and `renderColors()`, so the colour pass can go into the scene target after
  the shadow pass has used its own frame buffer (libGDX frame buffers do not nest: `end()` binds the window).
- No new library.

## Lifecycle/resource ownership
- The renderer owns the chain, the programs and the targets; `dispose()` frees them.
- Programs are compiled when an effect is first drawn and re-compiled after a hot reload (the material library's
  stamp). Targets are created when first needed, re-created on resize and freed after 120 unused frames.
- On Android, libGDX's managed `ShaderProgram`, `Mesh` and `FrameBuffer` objects are rebuilt after a context loss.

## Error handling
- API misuse throws `IllegalArgumentException` with the messages above, in dev and release builds (it is a code bug).
- Compile and assembly errors: logged once with the mapped file and line; dev runs draw the error look, release builds
  skip the effect. A post shader whose tiers exclude the running tier uses its fallback if that is a post shader, or
  is skipped (logged once).
- A scene target that the driver rejects (incomplete frame buffer) is retried with a depth render buffer instead of a
  depth texture; `u_depth` then reads 1.0 (logged once).

## Performance considerations
- No effect enabled: zero extra GPU work and no targets.
- Phone budget (LOW_POLY, measured on the developer's phone, Adreno 620, at 2340×1080 in the demo): the chain of glow,
  vignette and grade must keep 60 fps in `demo-shaders`. Glow works at a quarter size on `LOW_POLY` for this reason.
- Bandwidth: each effect reads and writes the window once; the chain merges nothing in this task (Q3).
- No allocation per frame after warm-up (test of the chain's bookkeeping; GL calls checked by the demo).

## Worked example
```java
@Override
public void enter() {
    PostEffects post = context.renderer().postEffects();
    post.clear();
    post.add("ember.glow").set("threshold", 0.7f).set("intensity", 1.2f);
    post.add("ember.vignette").set("strength", 0.4f);
    fade = post.add("ember.fade");               // amount 0: invisible until a transition
}

@Override
public void update(float delta) {
    if (dying) {
        fade.set("amount", Math.min(1f, fade.getFloat("amount") + delta));
    }
}
```

## Acceptance criteria
1. Without effects, the frame draws straight to the window and no frame buffer exists besides the shadow map.
2. `add("ember.glow")` makes emissive materials glow on desktop and the phone; removing it frees its targets within
   120 frames.
3. Each built-in effect visibly does what it says in `demo-shaders`, on desktop and the phone.
4. A custom post shader asset in the demo runs; editing it in a dev run recompiles it; a GLSL error logs its file and
   line and shows the error look.
5. A material shader in the chain, or a post shader in a material, fails with the messages above.
6. The UI and debug overlay are drawn after the chain and are not affected by it.
7. Resizing the window and pausing/resuming on Android keep the effects working.
8. The phone keeps 60 fps in `demo-shaders` with glow, vignette and grade on.

## Tests
- `ShaderFilesTest`: `post` parses; `post` with another feature is a problem; the new engine uniform names are
  rejected as parameters.
- `BuiltInShadersTest`: every built-in post shader and internal step assembles as portable GLSL (both version lines,
  no reserved words, balanced conditionals), and the post header's uniforms are engine uniforms.
- `PostEffectsTest` (headless, no GL): add, insert, remove, find, order; parameter checks and messages; material and
  post shaders kept apart; disabled effects are skipped by the chain's plan; target sizes per tier; the chain's
  per-frame planning allocates nothing.
- Demo test: the custom post shader is in the manifest.
- Manual (recorded in the implementation notes): desktop and phone screenshots with effects on, resize, pause and
  resume, frame rate on the phone.

## Implementation notes
- **Engine side:** `render.internal.PostChain` implements `PostEffects` and runs the chain; `RenderTargets` makes
  the scene target (RGBA8 + 24-bit depth texture with nearest filtering, since GLES 3.0 cannot filter depth
  linearly), two ping-pong targets and glow's two small targets on demand. `GdxRenderer.beginFrame` binds and clears
  the scene target when an effect is enabled; `endFrame(delta)` runs the chain into the window. `WorldPass` now calls
  gdx-gltf's `renderShadows()` and `renderColors()` itself, re-binding the scene target in between (libGDX frame
  buffers do not nest). The full-screen pass is one triangle.
- **Shader files:** the feature `post`; `MaterialLibrary.postEntry` assembles post stages with a header that adds
  `u_source`, `u_depth` and `u_texelSize`, follows post fallbacks only and skips an effect with none. Glow's bright and
  blur steps are assembled with glow's parameters so they read `u_threshold`, `u_softness`. If every effect fails in a
  release build, the scene target is blitted to the window.
- **Checked (2026-12-04), desktop** (RTX 4070, GL 3.3 core, 1280×720 window): each preset in `demo-shaders` at 181 fps
  (vsync), engine 0.15-0.2 ms; the debug overlay is drawn after the chain and unaffected:
  glow + grade + vignette (`F3-014-desktop.png`), pixelate with 6 levels (`F3-014-desktop-pixelate.png`), glow +
  the demo's scanlines (`F3-014-desktop-scanlines.png`), fade at half (`F3-014-desktop-fade.png`). Turning effects
  off frees the unused ping-pong target after 120 frames (logged).
- **Tests:** `PostEffectsTest` (6: list order and messages, material and post shaders kept apart, parameter checks,
  the frame's plan and no GL without effects, glow sizes per tier, no allocation per planned frame);
  `BuiltInShadersTest` gains 8 dynamic tests (5 built-in post shaders, 3 internal steps); `ShaderFilesTest` 1;
  `ShadersDemoTest` 1. Existing message expectations were updated for the new feature and built-in list.
- **Deviations:** glow takes six draws, not five (two blur rounds); the demo switches presets with space or a tap
  instead of a top-left tap; pixelation first snapped to block centres in one pass; it now renders a
  low-resolution target (see Changed below; phone `F3-014-phone-pixelate-low.png`).
- **Checked (2026-12-04), phone** (Adreno 620, 2340×1080): every preset at 59-60 fps (vsync), glow at a quarter
  of the screen (`F3-014-phone.png`, pixelate `F3-014-phone-pixelate.png`); after home and relaunch the targets come
  back and the chain draws as before.
- **Changed (2026-12-04, during I3-160):** the developer saw `ember.pixelate` flicker on the phone while the camera
  moved: each block took the one pixel at its centre, which jumps between details (outlines, foam, shadow edges)
  from frame to frame. Averaging each block (`F3-014-desktop-pixelate-averaged.png`,
  `F3-014-phone-pixelate-averaged.png`) only softened it ("not like smooth pixel art"), so pixelation now renders a
  low-resolution target, the design this section first set aside:
  - while an enabled `ember.pixelate` is in the plan, the scene target is window ÷ `pixelSize`, rounded up
    (`PostChain.lowSize`), so the world, outlines and every effect before pixelate draw whole pixels at that size
    (`u_screenSize` is that size in the world pass; effects before it use their own low ping targets);
  - pixelate reads its input with nearest filtering, so the window shows hard square pixels; effects after it run
    at window size (a vignette stays smooth);
  - hull outlines are at least one target pixel wide (`outline.vert`), so they never break into dashes.
  Phone, pixelate preset with the F3-016 sea in view: 60 fps (16.6 ms), up from 56 with averaging, because the world
  draws 25 times fewer pixels. Pixels still shift when the camera moves (the demo orbits); snapping the camera to
  the pixel grid would steady them and is left for the camera task (F3-019).
- **Not checked:** a window
  resize with effects on, the API 23 emulator, the render-buffer fallback, the dev-run error look of a broken post
  shader (covered by the same code path as F3-011's error mapping, not run).

## Risks/open questions
- **Q1 — public passes:** keep the pass list internal until a game needs its own pass? Proposed: yes; ADR3-011's
  `RenderPass` type comes when the first game-defined pass does.
- **Q2 — HDR:** RGBA8 scene target on both tiers? Proposed: yes for now; a float target on `SEMIREALISTIC` is a
  follow-up once the tier is measured.
- **Q3 — merging effects:** fold simple effects (vignette, fade, grade) into one draw? Proposed: not in this task;
  measure first.
- Risk: depth textures on old GLES 3.0 drivers (API 23 emulator not checked in this task); the render-buffer retry
  covers an incomplete frame buffer.
