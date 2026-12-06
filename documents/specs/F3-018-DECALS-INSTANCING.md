# F3-018 — Decals and instancing

- Status: Implemented (I3-180, 2026-12-04)
- Phase: 1
- Module / package: `ember-core` (`ember.render`, `ember.render.internal`, shader chunks)
- Depends on: F3-010 (world pass), F3-011 (shaders, materials), F3-013 (lights, fog), F3-016
- Tasks: I3-180

## Goal
Two things the first game draws in bulk (ROADMAP Phase 1, ADR3-009, spike S3-07's budget of 300 projectiles and 100
decals):
- **Decals:** bullet holes and scorch marks stuck flat on walls and floors, many at once, in one draw per texture,
  fading out and recycled, never saved (ADR3-006).
- **Instancing:** many entities showing the same model and material drawn with one instanced draw per model part,
  instead of one draw each.

## Scope
- **`Decals`** (`renderer.decals()`): a pool of textured quads in world space.
  - `DecalStyle` describes a kind of decal once (texture, size, tint, lifetime, fade); `spawn(style, position,
    normal, rotation)` places one and returns a handle; `despawn(handle)`, `clear()`, `count()`,
    `capacity()`/`setCapacity(n)` (default 256). When full, the oldest decal is replaced.
  - A decal is a square (or `width` × `height`) quad facing along the normal, lifted 1 cm off the surface against
    depth fighting, rotated about the normal.
  - Drawn unlit (ADR3-010) with the built-in `ember.unlit` shader: base colour texture × tint, alpha blended, depth
    test on and depth write off, fog applied, no outline, no shadow. After the opaque models and before the other
    transparent ones (material queue −1000).
  - Lifetime: 0 keeps it until replaced or despawned; otherwise it fades out over `fadeSeconds` at the end of its
    lifetime and is then removed.
  - All live decals are written into one dynamic mesh each frame and drawn in one draw call per texture.
  - Decals are cleared when the scene's world changes (scene switch, restart). They are not saved.
- **Instancing** (`Model.instanced`, default false): entities with `instanced = true` and the same `asset` and
  `material` form a group; each group is drawn with one instanced draw per model part.
  - Each entity's interpolated world matrix goes into a per-instance `mat4` attribute (`a_i_world`); the vertex stage
    uses it in place of the model's own matrix (shader chunk `ember/instancing.glsl`, define `instancedFlag`).
  - A shader supports instancing when its file lists the feature `"instanced"`; every built-in material shader that
    uses `ember/standard.vert` gets it. A group whose shader lacks it is drawn one draw per entity (dev runs log why
    once).
  - What instanced models do not get (stated in `Model.instanced`'s Javadoc, logged once in dev runs when set
    anyway): per-entity `MaterialParams` and `Model.flash`, outlines, their own point and spot lights (they get the
    sun, ambient light and fog), casting shadows (they receive them), skinning (a skinned asset is drawn per entity).
  - Normals are transformed by the instance matrix's 3×3 part, which is right for uniform scale.
- **Demo:** `demo-shaders` gets 300 instanced projectiles circling the island and scorch decals where they land.
- **Dev overlay:** draw calls count instanced and decal draws once each.

## Non-goals
- Projected (box) decals that wrap around curved geometry; quads suit the flat walls and floors of the first game.
  Later, if needed, through the scene depth of F3-016.
- Decals on moving entities (decals stay where they were placed).
- Instancing of skinned models, per-instance colours or parameters (a later addition: instance attributes for
  `MaterialParams`), GPU culling, LOD (Phase 9, spike S3-05).
- Frustum culling of single instances (the group is drawn whole).

## User-facing behaviour
- A game shoots a wall: `decals.spawn(scorch, hitX, hitY, hitZ, normalX, normalY, normalZ, randomAngle)`; the mark
  appears, stays for its lifetime, fades and is gone. 300 shots leave the newest 256 marks.
- A game spawns 300 projectiles with `Model("model.bullet")` and `instanced = true`: the overlay's draw calls grow by
  the bullet's part count, not by 300.

## API sketch
```java
@PublicApi
public final class DecalStyle {
    public String texture;               // manifest ID of a "texture" asset
    public float width = 1f, height = 1f;  // metres
    public final Color color = new Color(Color.WHITE);  // tint, alpha included
    public float lifetime;               // seconds; 0 = until replaced or despawned
    public float fadeSeconds = 1f;       // fade at the end of the lifetime
    public DecalStyle(String texture) { ... }
    public DecalStyle setSize(float size);            // width and height
    public DecalStyle setSize(float width, float height);
    public DecalStyle setLifetime(float seconds, float fadeSeconds);
}

@PublicApi
public interface Decals {
    int spawn(DecalStyle style, float x, float y, float z, float normalX, float normalY, float normalZ,
            float rotation);                         // degrees about the normal; returns a handle
    boolean despawn(int handle);                     // false when already gone
    void clear();
    int count();
    int capacity();
    void setCapacity(int capacity);                  // drops the oldest when smaller
}

public interface Renderer { ... Decals decals(); }

public final class Model { ... public boolean instanced; }
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** one style made at load, one `spawn` call per hit; instancing is one boolean on `Model`.
- **Names:** `spawn`/`despawn`/`clear` (pool vocabulary, guidelines "Pools and reuse"); `DecalStyle` like a material.
- **Units and conventions:** metres, degrees, seconds; the normal need not be unit length (normalised inside; a zero
  normal is an error).
- **Per-frame calls:** `spawn` and `despawn` allocate nothing (pooled slots, primitive arguments); the world pass
  writes into reused arrays.
- **Cost:** `spawn` and `despawn` are constant time; `setCapacity` reallocates (load time).
- **Internal state:** the style is read at `spawn` (later edits do not change placed decals); handles are ints with
  a generation, so a stale handle is refused, not aliased.
- **Misuse:** a null style or texture, a zero normal, size ≤ 0 or capacity < 1 throw `IllegalArgumentException`
  with the value; an unknown texture fails in dev runs at the first draw naming the texture, release builds log once
  and skip those decals; `instanced` with a skinned asset or a shader without `"instanced"` is drawn per entity and
  logged once.

## Data model
- `Model.instanced` is a public field, so prefabs set it: `"Model": {"asset": "model.bullet", "instanced": true}`
  (the component schema reads public fields).
- Shader files: the existing feature name `"instanced"` (already accepted by the parser) now means "the vertex stage
  takes its model matrix from `ember/transform.glsl`, which reads the instance attributes under `instancedFlag`".

## Dependencies
libGDX 1.14.2 instanced meshes (`Mesh.enableInstancedRendering`, GLES 3.0, which Ember3D requires, ADR3-004),
gdx-gltf's shader provider and scene manager. Nothing new.

## Lifecycle/resource ownership
- The decal mesh and the instanced mesh copies belong to the world pass; disposed with it, rebuilt after context
  loss like the other GL objects, and the instanced copies dropped when the asset generation changes (hot reload).
- Decal slots belong to `Decals`; nothing is handed out but handles.

## Error handling
As in Misuse above. GL errors are not checked per draw (as the rest of the world pass).

## Performance considerations
- Budget (low-poly tier, `TEST_PLAN.md`): 300 instanced projectiles and 100 decals add at most 2 ms on the phone
  over the same scene without them; 60 fps on desktop and the emulator.
- Decals: 4 vertices × 9 floats each, written every frame (256 decals ≈ 9 000 floats); one mesh upload.
- Instancing: 16 floats per instance per frame; one upload per group.
- Allocation test: spawning, despawning and preparing decal vertices for 1000 frames allocates nothing; grouping
  instanced entities allocates nothing after the first frame.

## Worked example
```java
DecalStyle scorch = new DecalStyle("texture.scorch").setSize(0.8f).setLifetime(20f, 2f);
renderer.decals().spawn(scorch, x, 0f, z, 0f, 1f, 0f, MathUtils.random(360f));

int bullet = world.create();
world.add(bullet, new Transform());
Model m = new Model("model.bullet");
m.instanced = true;
world.add(bullet, m);
```

## Acceptance criteria
1. Decals appear at the given position and orientation, fade at the end of their lifetime, and the oldest is
   replaced when full; a stale handle cannot despawn a newer decal.
2. Decals draw in one draw call per texture, over opaque models and under other transparent ones, with fog.
3. 300 instanced entities of one model draw in (parts) draw calls, at their interpolated transforms, lit by the sun,
   ambient light and fog, receiving the shadow; a skinned asset or a non-instanced shader falls back per entity.
4. No allocation per frame from decals or instanced grouping (allocation tests).
5. Desktop, the API 23 emulator and the phone run the demo with projectiles and decals; times recorded.

## Tests
- `DecalsTest` (headless): spawn and placement maths (corners for a floor and a wall, rotation, lift), lifetime and
  fade, recycling the oldest, stale handles, capacity changes, misuse messages, no allocation.
- `InstancingTest` (headless where possible): grouping key, instance data layout from world matrices, fallback rules
  (skinned, shader without the feature), Javadoc'd limits logged once.
- `BuiltInShadersTest`: every built-in material shader on `standard.vert` declares `"instanced"`; the instanced
  vertex stage assembles and declares the four instance attributes.
- Run checks: criteria 2, 3 and 5 in `demo-shaders`.

## Risks/open questions
- **Q1 — decal queue:** fixed −1000 so decals draw before other transparent materials; a game wanting decals over
  its water would need a queue setting. Proposed: not now.
- **Q2 — instanced transparency:** instances are not sorted back to front among themselves. Proposed: document it;
  fine for additive projectiles.
- Risk: instanced attributes on old GLES 3.0 drivers (API 23 emulator checks it).

## Implementation notes
- **Done (2026-12-04):**
  - Public: `Decals` (`renderer.decals()`), `DecalStyle`, `Model.instanced`, `Renderer.decals()`.
  - `DecalPool` (no GL): slots in spawn order in a linked list (oldest and any removal in constant time), handles
    with a global generation, corners computed at `spawn` (floors: u = +x, v = −z; walls: u level, v up), vertices
    written grouped by texture. Capacity at most 16 384 (4 vertices each must fit short indices).
  - `DecalDraw`: one dynamic mesh (position, texture coordinates, colour), one renderable per texture with
    `ember.unlit`, alpha blending, depth test without write, both faces, queue −1000.
  - `InstancedGroup` and `WorldPass.addInstance`: groups by asset, then material; a template instance resolves the
    parts as any model; per-entity fallback for skinned assets and shaders without `"instanced"` (logged once); dev
    runs log once when an instanced entity has `MaterialParams`, an `Outline` or a `Model.flash`.
  - Instanced models and decals are added to the colour pass after the shadow pass, so they cast no shadow.
  - Shaders: `ember/instancing.glsl` declares `u_worldTrans` and, under `instancedFlag`, `attribute mat4 a_i_world`;
    `ember/transform.glsl` and `standard.vert` use `EMBER_MODEL_MATRIX`. `EmberShaderProvider` adds
    `instancedFlag` for instanced meshes, and `EmberShader.canRender` keeps instanced and plain variants apart.
    Every built-in material shader (and the error shader) lists `"instanced"`; the outline shader does not.
  - The world is cleared of decals when it changes; instanced mesh copies are dropped on a world change or an asset
    reload.
- **Found on the way:** libGDX binds an instance attribute at its location **plus its unit** and keys locations by
  usage and unit. Four `vec4` attributes of unit 0 shared one location (the bolts drew nowhere), and four with units
  0-3 landed on the wrong locations; one `mat4` attribute with units 0-3 is what libGDX expects. `InstancingTest`
  checks the layout.
- **Demo:** `Projectiles` in `demo-shaders`: 300 instanced bolts (`model.rock`, `material.bolt`, emissive) fly arcs
  from the sea onto the island; one in four leaves a scorch decal (`texture.scorch`, made by `make_scorch.py`)
  lasting 8 s with a 2 s fade. Key 9 hides the bolts.
- **Tests:** `DecalsTest` (8), `InstancingTest` (3), the schema test (`Model.instanced`), a demo test for the
  projectiles' assets. `gradlew build`: 684 tests, all passing (`ember-core` 576, `demo-shaders` 13).
- **Measured (2026-12-04):**
  - Desktop (RTX 4070, 1280×720): 180 fps (the frame cap) in every preset; draw calls 123 with instancing against
    422 with `instanced = false` for the same frame (`F3-018-desktop.png`, `F3-018-desktop-not-instanced.png`).
  - API 23 emulator (`ember-api23`, host GPU): 32-42 fps in this session, the same with the bolts and decals hidden
    (key 9: 33-36 fps) and with no post effects and no outlines (36 fps at 71 draw calls). The emulator ran at
    56-57 fps in the F3-017 session the same day, so its speed in this session was set by the host, not by the
    scene; the bolts and decals cost nothing measurable on it (`F3-018-emulator.png`).
  - Phone (Adreno 620, 2340×1080), measured after the developer unlocked it: with every post effect off by key,
    60 fps (16.7 ms) with the 300 bolts and their decals and 60 fps with them hidden (key 9); vsync caps both, so
    they fit in the frame. Presets, against F3-017's run of the same scene without them: pixelate 54 fps / 18.5 ms
    (was 17.3), no effects 57 / 17.6 (was 17.6), fade 58 / 17.1 (was 17.1), edges 50 / 20.0 (was 19.1), default
    53 / 18.8 (was 17.8): at most 1.2 ms more, inside the 2 ms budget (`F3-018-phone.png`, preset 5).
- **Deviations:** the instance matrix is one `mat4` attribute (`a_i_world`), not four `vec4` (see above). The demo
  leaves a scorch for one bolt in four, so the island is not covered.
- **Risks:** the presets with glow stay under 60 fps on the phone (as in F3-016 and F3-017). Decals need at least one model in the world (the world pass returns early without one). Instanced
  transparent models are not sorted among themselves (Q2).
