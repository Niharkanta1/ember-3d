# F3-078 — Generated ground

- Status: Draft at template depth 2026-12-18, written with the rest of Phase 5b's specs (F3-076 to F3-094) for one
  review by the developer
- Phase: 5b
- Module / package: `kit-gameplay` (`kit.procgen`); `ember-core` (`ember.assets`, `ember.render`: models made from
  code); `kit-physics` (the height-field collision)
- Depends on: F3-038 (seeded generator), F3-039 (streaming), F3-076 (height field); spikes S3-10 and S3-11
- Tasks: I3-840

## Goal
Build each area of a generated sector as **uneven ground**: one height for every spot, the same on every device and
in whatever order areas load, with paths smoothed between gates, cliffs that are clearly cliffs, water where the ground
is low, colours from the area's theme, a drawn mesh and height-field collision. Made while playing in steps of at most
about 2 ms on the phone (S3-10).

## Scope
- **The heights rule** (`GroundRule`), integer-only as in S3-10 (Java `int`/`long`, no floating point), so the same
  seed gives the same millimetres everywhere:
  - value noise of 4 octaves on a world lattice, scaled by the theme's roughness;
  - terraces: heights rounded towards steps of the theme's terrace height (S3-10: 2.5 m), with a soft edge so that
    slopes come out either walkable (at most 45°) or cliffs (over 60°), little between;
  - **paths:** the plan's connections (door sockets of the room graph, F3-038) become paths 3 m wide from gate to gate
    through the area; along a path the ground is pulled to a smooth line between the gates' heights, no steeper than
    20°, with a shoulder of 2 m;
  - **gates** are flat pads of 4 × 4 m at the height the rule gives at the gate on the shared edge, so both areas agree;
  - **the water level** of the theme: ground below it is under water (F3-082 makes the water);
  - **area edges that are not gates** rise to a rim of cliffs, so the player leaves an area only by its gates (areas
    are joined by paths, GD3-002);
  - **the theme fades out towards the edges** (its roughness is the sector's base within 4 m of an edge), so two areas
    of different themes meet without a step.
  - `GroundRule.VERSION`, raised whenever a change alters any height; fixed-hash tests fail until it is.
- **Area size:** one plan cell of the streamer (F3-039) is 32 m; an area is its module's footprint in cells; heights
  every 0.5 m, so a 1 × 1 area has 65 × 65 samples, sharing its edge row with its neighbour.
- **Area modules as data:** `areas.json` lists the plan's modules (role, footprint, gate sockets, weight, tags) without
  a glTF; they become `RoomModule`s for `SectorGenerator` unchanged.
- **Themes as data** (`themes/<id>.theme.json`): roughness, terrace height, water level, colours (low, high, slope,
  cliff, path, shore), and the lists F3-079 and F3-080 read (props, grass, trees). Three to start: forest, quarry,
  ruins.
- **The drawn mesh:** vertex colours by height, slope and theme, smooth normals, the cartoon look (`ember.ground` of
  F3-083, `ember.toon` until it exists); a skirt of 1 m down along the edges so no crack shows between areas; made
  into a model through the new engine API below.
- **Models made from code** (`ember-core`): `Assets.createModel(id, MeshData)` registers a model asset from vertex and
  index arrays (position, normal, colour; optional UV), usable by `Model` like a loaded one, released with
  `Assets.unload(id)`. Its vertices can be rewritten (`MeshData` again) without making a new GL mesh when the size is
  the same. S3-10 and S3-11 rewrote pre-made glTF slots instead; the engine had no such API.
- **Collision:** a `GroundCollision` interface in `kit.procgen` (as `CharacterBackend`, `ARCHITECTURE.md` rule 8);
  `kit-physics` fulfils it with a static `HEIGHT_FIELD` body (F3-076).
- **Made in steps:** `GroundBuilder` is a `RoomBuilder` whose rooms are made over several frames: heights in four
  strips of 16 rows, the mesh in two halves, the upload, the collision; each step at most about 2 ms on the phone.
  `WorldStreamer` learns to run such builds: `RoomLoaded` is published when the last step is done, and a room that
  unloads while being built is cancelled.
- **Height queries:** `Ground.heightAt(x, z)` and `Ground.normalAt(x, z, out)` over the loaded areas (the triangle
  under the point), for scattering, the AI and the camera; `Float.NaN` where no area is loaded.

## Non-goals
- Scattering props and items, the checks: F3-079. Grass and trees: F3-080. Water: F3-082.
- Textures on the ground (vertex colours only, GD3-002).
- Caves, overhangs, bridges: one height per spot.
- Ground changed while playing (craters).

## User-facing behaviour
Walking through a sector, each area ahead appears as hills, hollows, terraces, cliffs and paths, coloured by its theme;
gates join areas at the same height; there is no hitch when an area is made.

## API sketch
```java
// kit.procgen
@PublicApi public final class GroundRule {
    public static final int VERSION = 1;
    public static final float SAMPLE_SPACING = 0.5f;
    /** The rule for a world seed, with the sector's themes. */
    public GroundRule(long worldSeed, Themes themes);
    /** Height in millimetres of the world sample (ix, iz) inside {@code area}; constant time, no allocation. */
    public int heightMm(AreaPlan area, int ix, int iz);
}

/** One area to build: its place, theme, gates and paths, from the sector layout. Immutable. */
@PublicApi public record AreaPlan(int sectorX, int sectorZ, int room, Theme theme, int minSampleX, int minSampleZ,
                                  int samplesX, int samplesZ, List<Gate> gates, List<Path> paths) { }

@PublicApi public final class Ground {               // what is loaded, for queries
    public float heightAt(float x, float z);         // NaN where no area is loaded
    public Vector3 normalAt(float x, float z, Vector3 out);
    public boolean isUnderWater(float x, float z);
    public AreaGround areaAt(float x, float z);      // null outside loaded areas
}

@PublicApi public final class AreaGround {           // one built area
    public AreaPlan plan();
    public int samplesX();  public int samplesZ();
    public float height(int sx, int sz);             // metres, local sample
    public float slopeDegrees(int sx, int sz);
    public boolean onPath(int sx, int sz);
}

@PublicApi public interface GroundCollision {        // fulfilled by kit-physics
    int create(World world, AreaGround ground);      // returns the body entity
}

@PublicApi public final class GroundBuilder implements StagedRoomBuilder {
    public GroundBuilder(Assets assets, GroundRule rule, Ground ground, GroundCollision collision, String material);
}

/** A room builder whose rooms take several frames; WorldStreamer steps it within its budget. */
@PublicApi public interface StagedRoomBuilder extends RoomBuilder {
    RoomJob start(World world, SectorLayout layout, SectorLayout.Room room, Matrix4 placement);
    interface RoomJob { boolean step(IntArray out); void cancel(); }   // true when done
}

// kit-physics
@PublicApi public final class PhysicsGround implements GroundCollision { public PhysicsGround(Physics physics); }

// ember-core, ember.assets
public interface Assets {
    /** Registers a model asset made from code; throws if the id is taken. */
    void createModel(String id, MeshData mesh);
    /** Rewrites a created model's vertices; the vertex and index counts must not change. */
    void updateModel(String id, MeshData mesh);
}
@PublicApi public final class MeshData {            // ember.render; reusable arrays, no allocation per update
    public float[] positions; public float[] normals; public float[] colours; public float[] uvs; public short[] indices;
    public int vertexCount; public int indexCount;
}
```
Happy path in a game:
```java
Themes themes = Themes.load(assets, "themes");
GroundRule rule = new GroundRule(seed, themes);
Ground ground = new Ground();
GroundBuilder builder = new GroundBuilder(assets, rule, ground, new PhysicsGround(physics), "material.ground");
WorldStreamer streamer = new WorldStreamer(world, events, generator, seed, builder, StreamSettings.defaults(32f));
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** five lines as above; themes and the material are data; everything else has defaults.
- **Names:** "ground", "height", "theme", "gate", "path" as GD3-002 uses them; `heightAt` and `normalAt` as
  `Physics`'s queries.
- **Units and conventions:** metres in the API, millimetres (`int`) only inside the rule; samples every 0.5 m; Y up.
- **Per-frame calls:** `RoomJob.step` (stepped by the streamer), `Ground.heightAt` and `normalAt` (no allocation,
  `out` parameter).
- **Cost:** `heightAt` is constant time (a map lookup of the area, then one triangle); a step is bounded by its strip.
- **Internal state:** `AreaGround` hands out values, not its arrays.
- **Misuse:** a builder used with a cell size other than 32 m → `IllegalArgumentException` naming both; a theme missing
  from `themes/` → `ProcgenException("area 4 of sector (0,1): theme 'swamp' is not in themes/")`.

## Data model
`areas.json` (modules), `themes/<id>.theme.json`; no save data (the ground is made again from the seed).
Heights are kept per loaded area as `int[]` millimetres and `float[]` metres for the mesh and collision; released with
the area.

## Dependencies
`kit.procgen` uses `ember-core` and `kit.common` only; the collision comes through `kit-physics` (`ember-physics`).
No new library.

## Lifecycle/resource ownership
The builder creates per area: a ground entity (Transform, Model of a created model `ground.<sector>.<room>`), the
collision body, and registers the `AreaGround` in `Ground`. The streamer destroys the entities on unload; the builder's
unload hook unloads the created model and removes the `AreaGround`. Created models are reused from a small pool
(three to five, by tier) so that no GL mesh is made while playing after the start.

## Error handling
Data errors (missing theme, bad colour, footprint that does not fit) throw `ProcgenException` at load with the file and
the field. A step that runs over budget is logged in dev mode with its name and time, never thrown.

## Performance considerations
- **Phone (release):** every step at most 2 ms at worst over 20 areas; an area made in about 12–15 frames (S3-10's
  estimate). Desktop: every step under 0.5 ms.
- Heights of a whole area alone: under 2.5 ms on the phone (S3-10: 2.2–2.7 ms; split in four).
- Allocation: none per step after the pool is warm (arrays reused).
- The drawn ground's cost on the phone is F3-083's subject (bare ground took 18.5 ms at full resolution, S3-11).

## Worked example
```json
// themes/quarry.theme.json
{ "roughness": 0.8, "terraceHeight": 2.5, "waterLevel": -1.0,
  "colours": { "low": "#9a8f78", "high": "#c9c0a8", "slope": "#8a7f6a", "cliff": "#6f675a",
               "path": "#b8a98a", "shore": "#a89d80" },
  "props": "scatter.quarry", "grass": "cover.quarry-grass", "trees": "cover.quarry-trees" }
```

## Acceptance criteria
1. Heights of 20 fixed areas hash to fixed values in a test (`GroundRuleTest`); the same hash on desktop and the phone.
2. Two neighbouring areas share their edge heights exactly, loaded in either order; gates are flat and level on both
   sides.
3. Every path from gate to gate is no steeper than 20° and 3 m wide; rims are cliffs over 60°; of all ground cells at
   most 5% lie between 45° and 60° (S3-10 had 7.5% without the soft terraces).
4. The capsule character walks every path of a 12-area sector from the first gate to the last without a jump.
5. No step on the phone over 2 ms in a run through 20 areas at 8 m/s (three rounds); median frame time not raised by
   more than 1 ms by making areas.
6. `heightAt` agrees with a ray down on the collision within 1 mm at 1,000 random points.
7. `Assets.createModel` and `updateModel` work on desktop and Android; no GL mesh is created after the pool is warm
   (counted).
8. Themes load from data; a broken theme file gives the error above.

## Tests
`GroundRuleTest` (fixed hashes, integer-only, edge sharing, gates, paths, rim, slope histogram), `GroundBuilderTest`
(steps, cancel on unload, pool reuse, `RoomLoaded` after the last step), `GroundTest` (queries against rays),
`CreatedModelTest` in `ember-core` (create, draw, update, unload), `ThemesTest`. A demo (`demos/demo-ground`, new) runs
a sector with the three themes and a capsule; it is where the phone is measured and the pictures are taken.

## Risks/open questions
1. **Dull or unfair ground** (GD3-002 risk 6): tuned in play with the demo; the numbers in themes are a first guess.
2. **The streamer's change** (stepped rooms) touches `WorldStreamer`, which Ember Shooter uses. Ember Shooter's
   builder is not staged, so it keeps working unchanged; its tests must pass unchanged.
3. **A new demo** (`demo-ground`) instead of adding to `demo-world`: proposed so that Ember Shooter's demo stays flat.
