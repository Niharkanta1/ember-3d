# F3-095 — The `ember-nav` module and building navmeshes

- Status: Implemented 2026-12-21 (I3-1000), measured on desktop only; approved by the developer 2026-12-21 with the rest
  of Phase 6's specs (F3-095 to F3-101), every
  proposal as written (the nav worker thread included); the
  numbers marked "S3-04" are set by the spike's finding
- Phase: 6
- Module / package: `ember-nav` (new; `dev.ember3d.nav`, short `ember.nav`; recast4j only in `dev.ember3d.nav.internal`)
- Depends on: S3-04 (recast4j), ADR3-008, `ember.debug` (drawing), `ember.ecs`
- Tasks: I3-1000

## Goal
Add the optional module `ember-nav` beside the grid navigation (`ember.navgrid`, which is not changed): **build a
navigation mesh from triangles**, alone or as tiles, describe what may be walked (areas and off-mesh links), save and
load it as bytes, and draw it for debugging. Path queries (F3-096), crowds (F3-097), changes and streaming (F3-098) and
the inputs from levels and ground (F3-099) build on it.

## Scope
- **The module:** `ember-nav` with `api project(':ember-core')` and `implementation` of the recast4j modules S3-04
  picks (`recast`, `detour`, `detour-crowd`; the tile cache only if the spike chooses it). Added to `settings.gradle`,
  to the module check in the root `build.gradle` (`':ember-nav': platformModules`, rule 8), to the dependency register
  (`TECHNICAL_DECISIONS.md`, version and licence) and to the module table (`ARCHITECTURE.md`). An ArchUnit rule: no
  `org.recast4j` type outside `dev.ember3d.nav.internal`. Android minSdk: 23 if the jars pass the API check, else 29
  set by the build for every game whose core uses `ember-nav`, as for `ember-physics` (S3-04 decides).
- **Settings** (`NavMeshSettings`): cell size and height, the agent's radius, height, step (`maxClimb`) and slope,
  the smallest region kept, edge length and error, detail sampling, and the tile size (0 for one solo mesh).
  Defaults for a human-sized agent: cell 0.3 m, cell height 0.2 m, radius 0.4 m, height 1.8 m, climb 0.4 m, slope 45°,
  tile 32 m (one generated area, F3-078).
- **Input** (`NavInput`): world-space triangles with an area per triangle (`addTriangles`), height grids
  (`addHeights`, for generated ground without making a triangle list by hand), **area volumes** that mark a box or a
  prism with an area (water, a door, "not walkable"), and **off-mesh links** (`NavLink`: start, end, radius,
  one-way or both, a kind: `JUMP`, `DROP`, `LADDER`, `DOOR`, `CUSTOM`, and a user number). Reused between builds.
- **Areas** (`NavAreas`): up to 32 named areas with a number each; built in: `NONE` (not walkable), `GROUND`,
  `WATER`, `DOOR`, `GRASS`; a game registers its own (`NavAreas.define("mud")`). Their costs are set per query filter
  (F3-096), not here.
- **Building** (`NavMeshBuilder`): `build(input, settings)` makes a solo mesh or every tile; `buildTile(input,
  settings, tileX, tileZ, out)` makes one tile's data. Building is the expensive part: it never runs inside a frame of
  play on the main thread (see "Threads").
- **The mesh** (`NavMesh`): holds the built tiles; `addTile`, `removeTile`, `hasTile`, `tileCount`, bounds,
  `polygonCount`; `dispose()`. Not thread-safe; used on the main thread except while a worker builds tile data, which
  is handed over whole.
- **Saving** (`NavMeshBytes`): `write(mesh)` gives bytes; `read(bytes)` makes a mesh, with a header (magic, a format
  version, the settings' hash) checked on reading. Files are read through `ember.assets` (rule 10); `ember-nav` sees
  only bytes.
- **Threads:** the coding rules allow no threads but asset loading and the sound worker. This spec proposes one more,
  documented: **the nav worker**, one daemon thread that builds tile data from a copied input and returns it through a
  queue that the main thread empties (`NavBuilds.poll`, a bounded number of tiles a frame). It touches no GL, no ECS
  and no shared mutable state. If the developer prefers no thread, tiles are built only behind loading screens and
  F3-098's run-time rebuilds are left out.
- **Drawing** (`NavMeshDrawing`): polygons, edges, off-mesh links and areas in colours, through `ember.debug`'s
  canvas; switched by the dev tools' debug toggles.

## Non-goals
- Any change to `ember.navgrid`, `kit.ai`'s grid paths or flow fields, or the games and demos that use them.
- Queries, crowds, run-time changes (F3-096 to F3-098); reading levels and ground (F3-099).
- An editor for navmeshes (Phase 7); Recast's layered heightfields beyond what tiles give.

## User-facing behaviour
A developer gives triangles and gets a navmesh that follows floors, ramps and stairs up to the agent's slope and step,
leaves the agent's radius from walls, joins floors above each other correctly (a bridge over a road gives two layers)
and shows it in the debug view.

## API sketch
```java
// dev.ember3d.nav
@PublicApi public final class NavMeshSettings {
    public float cellSize = 0.3f, cellHeight = 0.2f;
    public float agentRadius = 0.4f, agentHeight = 1.8f, agentClimb = 0.4f, agentMaxSlope = 45f;
    public float minRegionSize = 2f;          // metres of side; smaller islands are dropped
    public float maxEdgeLength = 12f, maxEdgeError = 1.3f;
    public float detailSampleDistance = 6f, detailSampleMaxError = 1f;
    public float tileSize = 32f;              // metres; 0 = one solo mesh
    public long hash();                       // written into saved meshes
}

@PublicApi public final class NavAreas {
    public static final int NONE = 0, GROUND = 1, WATER = 2, DOOR = 3, GRASS = 4;
    public static int define(String name);    // next free number, at most 31; same name gives the same number
    public static int find(String name);      // -1 if not defined
}

@PublicApi public enum NavLinkKind { JUMP, DROP, LADDER, DOOR, CUSTOM }

@PublicApi public final class NavInput {
    public void addTriangles(float[] vertices, int vertexCount, int[] indices, int indexCount, int area);
    public void addTriangles(float[] vertices, int vertexCount, int[] indices, int indexCount, Matrix4 transform, int area);
    public void addHeights(float originX, float originZ, float spacing, int samplesX, int samplesZ, float[] heights, int area);
    public void markBox(BoundingBox box, int area);
    public void markPrism(float[] xzOutline, float minY, float maxY, int area);
    public void addLink(Vector3 start, Vector3 end, float radius, boolean bothWays, NavLinkKind kind, int userId);
    public void clear();
    public BoundingBox bounds(BoundingBox out);
}

@PublicApi public final class NavMeshBuilder {
    public NavMeshBuilder(NavMeshSettings settings);
    /** Builds a solo mesh, or every tile of the input's bounds. Takes tens to hundreds of ms: not while playing. */
    public NavMesh build(NavInput input);
    /** One tile's data, for a tiled mesh; safe on the nav worker with its own input. */
    public boolean buildTile(NavInput input, int tileX, int tileZ, NavTileData out);
}

@PublicApi public final class NavMesh implements Disposable {
    public NavMesh(NavMeshSettings settings, BoundingBox worldBounds);   // empty, tiled
    public void addTile(NavTileData data);              // replaces a tile already there
    public boolean removeTile(int tileX, int tileZ);
    public boolean hasTile(int tileX, int tileZ);
    public int tileX(float x); public int tileZ(float z);
    public int tileCount(); public int polygonCount();
    public NavMeshSettings settings();
    public void dispose();
}

@PublicApi public final class NavMeshBytes {
    public static byte[] write(NavMesh mesh);
    public static NavMesh read(byte[] bytes, NavMeshSettings expected);   // NavMeshFormatException if not matching
}

@PublicApi public final class NavBuilds implements Disposable {        // the nav worker
    public NavBuilds(NavMeshSettings settings);
    public void request(NavInput copiedInput, int tileX, int tileZ, int requestId);   // input owned by the worker
    public boolean poll(NavTileData out);                                  // main thread, one result
    public int pending();
    public void dispose();                                                 // stops the thread
}

@PublicApi public final class NavMeshDrawing {
    public static void draw(NavMesh mesh, DebugCanvas canvas, boolean areas, boolean links);
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** `new NavMeshBuilder(new NavMeshSettings()).build(input)` with triangles in `input`; all else optional.
- **Names:** Recast's common words: navmesh, tile, area, off-mesh link, agent radius, climb, slope.
- **Units and conventions:** Y up, metres, degrees; tiles counted from the mesh's bounds' minimum corner.
- **Per-frame calls:** `NavBuilds.poll` and `NavMeshDrawing.draw`; neither allocates once warm (the drawing reuses its
  arrays; the poll moves a finished tile's arrays, made on the worker).
- **Cost:** `build` and `buildTile` say in their Javadoc that they take tens of milliseconds or more; `addTile` and
  `removeTile` are cheap (S3-04 measures them).
- **Internal state:** no recast4j object is handed out; `NavTileData` is opaque and used once.
- **Misuse:** a settings value of 0 or below → `IllegalArgumentException` naming it; `cellSize` larger than
  `agentRadius` → a warning in the log (the mesh would be too coarse); a 33rd area → `IllegalStateException` naming
  the areas defined; `NavMeshBytes.read` with other settings → `NavMeshFormatException` naming the expected and found
  hashes; using a disposed mesh → `IllegalStateException`.

## Data model
`NavMeshSettings` (plain fields), `NavInput` (growing float and int arrays, reused), `NavTileData` (one tile's built
bytes or recast4j data, opaque), `NavMesh` (recast4j's mesh with its tiles), the saved bytes: magic `E3NM`, format
version 1, the settings' hash, then the tiles as recast4j writes them.

## Dependencies
`ember-core` (`ember.core`, `ember.debug`, libGDX math), recast4j (S3-04: version and modules), nothing else.

## Lifecycle/resource ownership
A mesh belongs to whoever built or read it and is disposed by it (a scene, usually). `NavBuilds` owns its thread and
is disposed with the scene; results not polled are dropped. Inputs passed to `request` belong to the worker until
their tile is polled.

## Error handling
As in the API review. A build that gives no polygons is not an error: the mesh is empty and the log says why the
input gave none (no triangles under the agent's slope, too small, outside the bounds). Exceptions thrown inside the
worker are returned with the tile (`NavTileData.failed()`) and logged with the tile and request numbers.

## Performance considerations
On the phone (S3-04 sets the final numbers): a 32 m tile at most 50 ms on the worker; `addTile` at most 0.5 ms on the
main thread; a 100 × 100 m level read from bytes at most 100 ms behind the loading screen. Built in a benchmark in
`ember-nav`'s tests and measured on the phone in the demo (F3-101).

## Worked example
```java
NavInput input = new NavInput();
input.addTriangles(level.vertices, level.vertexCount, level.indices, level.indexCount, NavAreas.GROUND);
input.markBox(poolBounds, NavAreas.WATER);
input.addLink(ledgeTop, ledgeFoot, 0.5f, false, NavLinkKind.DROP, 0);
NavMesh mesh = new NavMeshBuilder(new NavMeshSettings()).build(input);
NavMeshDrawing.draw(mesh, debugCanvas, true, true);
```

## Acceptance criteria
1. A test level (floors, ramps of 20 and 50 degrees, a 0.3 m and a 0.6 m step, a bridge over a road) gives a mesh on
   the 20 degree ramp, the 0.3 m step, the bridge and the road under it, and none on the 50 degree ramp or up the
   0.6 m step.
2. Built solo and tiled, the test level gives the same walkable surface (every sample point found on both).
3. Written and read back, a mesh gives the same polygons; reading with other settings fails with the error.
4. A tile built on the worker and polled equals the same tile built on the main thread.
5. No recast4j type in the public API (ArchUnit); the module check refuses `ember-nav` depending on anything but
   `ember-core`; the Android release build of a game using it passes.

## Tests
`NavMeshBuilderTest` (criterion 1, areas, volumes, links), `NavMeshTilesTest` (2, add, remove), `NavMeshBytesTest`
(3), `NavBuildsTest` (4, failures, dispose), `NavAreasTest`, the ArchUnit rule and the module check (5).

## Risks/open questions
1. **The nav worker** is a new thread (see "Threads"). The developer decides; the guidelines' thread rule is amended if
   accepted.
2. **minSdk:** if recast4j needs API 29, Ember Shooter (minSdk 23) cannot use navmeshes without moving to 29.
3. **Garbage:** recast4j allocates while building; that is acceptable on the worker or behind a loading screen, not in
   a frame (F3-096 and F3-097 deal with queries and crowds).
4. **Version:** `main` compiles for Java 21; if no release runs on Android, the choice is an older release or a
   build of our own from source (an ADR, not this spec).

## Implementation notes (I3-1000, 2026-12-21)
**Built**
- The module `ember-nav` as in the scope, with recast4j 1.5.12 (`recast` and `detour`) only in
  `dev.ember3d.nav.internal`. Games whose core uses it get Android minSdk 24 from the build (S3-04), 29 with physics.
- Rules: `recastOnlyInternalRule`, recast4j among the types hidden from public APIs, and `noThreadsRule` taking the
  documented worker classes (`internal.NavWorker` is the only one in `ember-nav`).
- A triangle is walked on its front (counter-clockwise seen from above); its back and steep sides still block. A
  mirrored transform keeps the front.
- Height samples that are not a number are holes in the ground.

**Good to know**
- A mesh lies above the ground by up to a cell's height plus the detail error (about 0.2 m on flat ground, up to
  0.4 m at the foot of a ramp): it is for finding ways; feet stay on the ground by collision or heights (F3-096).
- Detour finds polygons by their boxes: a ramp is found from far above or below, so a query must check the height it
  gets back (the tests' `MeshProbe` does; F3-096 must too).
- The inside of a hollow box tall enough to stand in has a mesh of its own that nobody reaches.

**Checked**
- `ember-nav` 38 tests: `NavMeshBuilderTest` (criterion 1 solo and with 16 and 32 m tiles, areas, volumes, heights,
  links, misuse), `NavMeshTilesTest` (criterion 2 on a 0.5 m raster of the whole level, both ways; tiles added,
  removed, replaced, refused), `NavMeshBytesTest` (3), `NavBuildsTest` (4: 16 tiles from the worker give the same bytes
  as the main thread's; a failed build comes back and the next one works; the thread ends), `NavAreasTest`,
  `NavMeshDrawingTest`, `ArchitectureTest`, `NavMeshBenchmarkTest`.
- Criterion 5: the module check refused `ember-nav` with a dependency on `kit-gameplay`; `demo-empty`, using the
  builder, the bytes and the worker for this check only, passed its Android release build with minSdk 24. It was built,
  not run on a device.
- Desktop, best of ten: a 32 m tile of heights with boxes 10.3 ms, `addTile` 0.040 ms, a 96 x 96 m mesh of 9 tiles
  read from 32 kB in 0.35 ms. The phone's numbers come with S3-04's phone rounds and F3-101.

**Deviations**
- Tiles are counted from the world's origin, not from the bounds' minimum corner: one place is the same tile whatever
  the input's bounds are, which streaming needs (F3-098). Tile numbers can be negative.
- The cell size is fitted so that a whole number of cells makes a tile (0.3 m becomes 32 m / 107).
- `NavMeshDrawing.draw` takes the `DebugOverlay`, the public drawing API, instead of the `DebugCanvas` behind it; it
  draws while the overlay is shown.
- `detour-crowd` and the tile cache are not dependencies yet; they come with the tasks that use them (F3-097, F3-098).
- A mesh holds at most 4096 tiles at a time. An empty tile given to `addTile` clears its place.
- The saved bytes also hold the bounds and a checksum, so damaged files are refused.
- A link's polygon has the area `GROUND`; its kind is kept as a polygon flag, for the filters of F3-096.
- A volume marked `NONE` cuts exactly its shape, without the agent's radius around it.
- Added: `NavInput.set` and `triangleCount`, `NavAreas.name`, `NavTileData.isEmpty`.
- minSdk 24 follows S3-04's proposed finding; its phone rounds and its acceptance are still open.
