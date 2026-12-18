# F3-080 — Ground cover: grass and trees

- Status: Draft at template depth 2026-12-18, written with the rest of Phase 5b's specs (F3-076 to F3-094) for one
  review by the developer
- Phase: 5b
- Module / package: `ember-core` (`ember.render`, `render.internal`, the shader `ember.grass`); `kit-gameplay`
  (`kit.procgen`)
- Depends on: F3-018 (instancing), F3-074 (wind), F3-077 (render fixes), F3-078 (ground), F3-083 (tiers); spike S3-11
- Tasks: I3-860

## Goal
Cover the generated ground with grass of several kinds and jungle trees, as S3-11 showed, but cheap enough to make
while playing on the phone: grass as **instanced tufts with a small per-instance record** instead of rewritten meshes
(S3-11: 29–38 ms a kind to make), placed in **one pass over the lattice** for all kinds, spread over frames at under
2 ms; wind and fading in an engine shader; density and range by quality tier. Trees as instanced models with static
trunks, made two rows of the lattice a frame.

## Scope
- **Drawing many copies without entities** (`ember.render`): a `ModelInstances` component holds a model, a material
  and a buffer of per-instance records; the world pass draws it in one instanced draw per model part, culled by its
  bounds as a whole (F3-036). One record is 16 bytes:
  `x, z` (16-bit each, centimetres from the component's origin), `y` (16-bit, millimetres from the origin's height
  minus 32 m), `size` (8-bit, 0.5–1.5), `turn` (8-bit, 256 steps), `tint` (8-bit, an index into the material's
  palette of 8), `sway` (8-bit, 0–1), 2 bytes spare. Growing and shrinking the buffer reuses its GL buffer.
- **The shader `ember.grass`** (`grass.shader.json`, features `instanced`, `fog`, `lit`): reads the record; bends the
  tuft by the wind of the environment (F3-074's wind direction and strength), weighted from root to tip, with a gust
  noise; shrinks tufts into the ground beyond `fadeStart`–`fadeEnd` metres from the camera; toon-lit with the ground's
  colour at the root blending into the tint at the tip. Its tuft models are made in Blender (or by script) with the
  root at y = 0 and a vertex colour channel for the bend weight.
- **Ground cover rules** (`cover/<id>.cover.json`, named by a theme): grass kinds (model, density per m², slope limit,
  not under water, not on the path, a noise that makes meadows, tint palette, size range) and tree kinds (model, prefab
  for the trunk's body, lattice spacing, where: noise for jungle, near water for palms, slope limit, scale range).
- **Placement, one pass:** a lattice of 0.4 m for grass and 1.6 m for trees, integer-seeded per area; each lattice
  point decides its kind (or none) once, so all kinds are placed in one scan; the area's records are written strip by
  strip, at most 2 ms a step on the phone; then uploaded in one step (S3-11: 0.7 ms).
- **Trees:** each tree is an entity with an instanced `Model` and, except bushes, a static capsule trunk from its
  prefab (`kit.procgen` names a prefab; it does not know physics). Two lattice rows a step.
- **Shadows under trees:** instanced models cast no shadow (F3-018). Decided here: **the canopy's shade is baked into
  the ground's vertex colours** (trees are planned before the ground mesh is coloured, a darkening of up to 35% under
  each canopy's radius), which costs nothing per frame; the desktop tier additionally lets instanced trees cast real
  shadows (the shadow pass learns to draw instanced batches). The developer may choose otherwise (risk 1).
- **By quality tier** (F3-083): grass density, fade range and which kinds are drawn; on the phone's default, short grass
  only within 18 m of the camera and half the density; trees always.
- **The see-through window** (F3-081) is listed by the trees' material, not by grass.

## Non-goals
- Grass that bends away from the player or is cut by shots.
- Trees that break or sway as bodies; falling leaves.
- Hand-placed grass in the map editor (later, with the same component).

## User-facing behaviour
Areas have meadows of tall and flowering grass, short grass elsewhere, swaying in the weather's wind and fading out in
the distance; jungles of broadleaf trees, palms by water, tall canopies and bushes; shade under trees. No hitch when an
area appears.

## API sketch
```java
// ember.render
@PublicApi public final class ModelInstances {          // component
    public String model;                                 // asset id
    public String material;                              // usually one with shader ember.grass
    /** Sets the records' count, keeping the buffer; returns the record array to write (16 bytes each). */
    public ByteBuffer records(int count);
    /** Marks the records written; they are uploaded before the next frame. */
    public void changed();
    public final BoundingBox bounds = new BoundingBox(); // set by the writer; culling uses it
}
@PublicApi public final class InstanceRecord {          // helpers to write one record
    public static void put(ByteBuffer to, int index, float x, float y, float z, float size, float turnDegrees,
                           int tint, float sway);
}

// kit.procgen
@PublicApi public final class CoverRules { public static CoverRules parse(JsonValue json, String source); }
@PublicApi public final class CoverPlanner {
    /** Plans one strip of lattice rows into the area's grass records and tree list; bounded work. */
    public boolean step(AreaGround ground, CoverRules rules, long seed, CoverArea out);
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** a theme names its cover file; `GroundBuilder` (F3-078) plans and spawns cover as further steps.
- **Names:** "instances", "record", "cover", "tuft".
- **Units and conventions:** metres and degrees in `InstanceRecord.put`; packed units documented in one place.
- **Per-frame calls:** none by the game; the world pass draws the component; wind comes from the environment.
- **Cost:** `records(count)` grows the buffer when needed (named); a step is bounded by its rows.
- **Internal state:** the record buffer is the component's; `changed()` is the dirty flag (no other way to upload).
- **Misuse:** a material whose shader lacks `instanced` → dev-mode error naming the material, nothing drawn; a record
  outside ±327 m of the origin → `IllegalArgumentException` from `put`.

## Data model
`cover/*.cover.json`; tuft and tree models under `models/cover/`. Nothing saved.

## Dependencies
`ember-core` and `kit.procgen` only. Models are made in Blender (the add-on, F3-037) or by a script in the demo.

## Lifecycle/resource ownership
Each area has one `ModelInstances` entity per grass kind and its tree entities; destroyed with the area. GL buffers are
pooled by the world pass and reused when an area's entity is destroyed.

## Error handling
Data errors at load; a missing tuft model is the magenta fallback in dev mode and an error in release, as other models.

## Performance considerations
- **Making on the phone:** every step at most 2 ms (S3-11: 29–38 ms a kind when scanning the lattice per kind and
  rewriting meshes); an area's grass and trees in at most 20 steps.
- **Drawing on the phone** with F3-083's render scale: grass at the phone default at most 2.5 ms over the bare ground,
  trees at most 2 ms (S3-11: 5 and 1–2.6 ms at full resolution). Measured in I3-980 and written into F3-094.
- Memory: about 50 KB of records per area at full density.
- No allocation per frame or per step after the first area.

## Worked example
```json
{ "grass": [ { "kind": "short", "model": "model.tuft-short", "density": 6, "slope": 40, "tints": "palette.grass" },
             { "kind": "tall", "model": "model.tuft-tall", "density": 4, "meadow": 0.55, "slope": 30 } ],
  "trees": [ { "kind": "broadleaf", "model": "model.tree-broadleaf", "trunk": "prefab.trunk-broadleaf",
               "spacing": 1.6, "jungle": 0.5, "slope": 30, "scale": [0.8, 1.3] },
             { "kind": "palm", "model": "model.tree-palm", "trunk": "prefab.trunk-palm", "nearWater": 4 } ] }
```

## Acceptance criteria
1. Grass and trees of 20 areas hash to fixed values, the same on desktop and the phone.
2. No grass under water, on the path or steeper than its limit; no tree on the path or within 3 m of a gate.
3. No step over 2 ms on the phone (release, three rounds, 20 areas); records uploaded in one step under 1 ms.
4. Wind from the environment bends the grass; a weather change shows within a second.
5. Grass fades out between `fadeStart` and `fadeEnd` without popping; density follows the tier.
6. Canopy shade shows on the ground under trees; desktop tier: instanced trees cast shadows.
7. Draw calls: one per grass kind per area and one per tree kind per area (S3-11: 75 with everything).

## Tests
`InstanceRecordTest` (packing round trip), `ModelInstancesTest` (headless: buffer reuse, bounds, dirty flag),
`CoverPlannerTest` (hashes, rules, one pass, step bounds), `GrassShaderTest` (the shader compiles on GL 3.3 and
GLES 3.0 headers), shadow-pass test for instanced batches. Pictures and phone numbers in `demo-ground`.

## Risks/open questions
1. **Shade under trees** (S3-11 consequence 5): baked shade in the ground's colours is proposed; the alternatives are a
   blob shadow per tree near the player or not instancing the nearest trees. The developer decides in the review.
2. **Tuft models:** made by script in the demo for a start (crossed blades); proper ones in the game's art.
3. **Wind** depends on F3-074's wind being readable by a shader each frame (`EnvironmentStage`); if it is not, this
   task adds the uniform.
