# F3-098 — Navmesh changes and streaming

- Status: Implemented 2026-12-21 (I3-1030), measured on desktop only; approved by the developer 2026-12-21 with the
  rest of Phase 6's specs (F3-095 to F3-101), every proposal as written (the nav worker thread included). Tiles with
  obstacles are rebuilt on the nav worker; the tile cache that S3-04 proposed is not used (see the notes)
- Phase: 6
- Module / package: `ember-nav` (`ember.nav`)
- Depends on: F3-095 (tiles, the nav worker), F3-096, F3-097
- Tasks: I3-1030

## Goal
Keep a tiled navmesh true while the world changes and moves: **doors that open and close** (cheap, no rebuild),
**obstacles that appear, move or break** (their tiles rebuilt on the nav worker), and **tiles that come and go** with
the player in a streamed world. Agents and paths learn which tiles changed.

## Scope
- **Area switches** (no rebuild): `mesh.setArea(box, area)` changes the area of the polygons whose centres lie in a
  box (a door's `DOOR` polygons set to `NONE` when it closes and back when it opens); `mesh.setEnabled(box, flag)` for
  whole bridges or lifts. Takes effect in the next query; costs a walk over the box's tiles' polygons.
- **Obstacles** (`MeshObstacle` component): a cylinder (radius, height) or a box (half sizes, turn about Y) at the
  entity's transform. The **`MeshObstacleSystem`** (`UPDATE` phase) marks a tile dirty when an obstacle is added,
  removed, or moved more than its `moveThreshold` (0.5 m) or turned more than 15 degrees; dirty tiles are rebuilt from
  their input with the obstacles cut in as `NONE` volumes, on the nav worker, at most `rebuildsPerSecond` (default 8),
  oldest first. If S3-04 finds the tile cache cheaper, obstacles go through it instead, with the same component and
  system.
- **Tile sources** (`NavTileSource`): an interface a game or a kit fulfils, giving a tile's input (triangles, heights,
  volumes, links) for a tile position, or nothing where there is no ground. F3-099's level and ground sources are two.
- **Streaming** (`NavStreamer`): keeps the tiles within a radius of a focus (the player) built and removes those
  outside a larger radius; requests missing tiles from the source on the nav worker, nearest first; adds at most
  `tilesPerFrame` (default 1) finished tiles a frame. A tile asked for again while building is not asked twice.
- **Telling agents:** after tiles are added, replaced or removed, `NavTilesChanged` (the tile positions) is raised;
  the crowd re-plans agents whose corridor crosses them; followers of `NavMeshPath`s re-find (F3-100).
- **Not walkable while unknown:** an agent whose target lies in a tile not yet built goes to the nearest built point
  and waits (`NO_WAY` until the tile comes).

## Non-goals
- Rebuilding a solo (untiled) mesh at run time: a level that changes is built tiled.
- Moving platforms carrying agents (a game moves those agents itself or uses off-mesh links; Phase 7c may revisit).
- Saving obstacles: the game saves its props (as Tumble Valley does) and they are obstacles again when loaded.

## User-facing behaviour
A door closes and guards go round by the other corridor; a crate pushed into a corridor makes agents walk round it
within a fraction of a second; walking across a streamed world, the mesh ahead is ready before the player gets there.

## API sketch
```java
// dev.ember3d.nav
@PublicApi public final class MeshObstacle {               // component
    public enum Shape { CYLINDER, BOX }
    public Shape shape = Shape.CYLINDER;
    public float radius = 0.5f, height = 1f;               // cylinder
    public final Vector3 halfSize = new Vector3(0.5f, 0.5f, 0.5f);   // box, turned with the transform about Y
    public float moveThreshold = 0.5f;
}

@PublicApi public final class MeshObstacleSystem extends EntitySystem {
    public MeshObstacleSystem(NavMesh mesh, NavTileSource source, NavBuilds builds);
    public int rebuildsPerSecond = 8;
    public int dirtyTiles();
}

@PublicApi public interface NavTileSource {
    /** Fills {@code out} with the tile's input, in world space, padded by the agent radius; false if no ground there. */
    boolean tileInput(int tileX, int tileZ, NavInput out);
}

@PublicApi public final class NavStreamer {
    public NavStreamer(NavMesh mesh, NavTileSource source, NavBuilds builds);
    public float keepRadius = 64f, dropRadius = 96f;       // metres
    public int tilesPerFrame = 1;
    public void update(float focusX, float focusZ);        // once a frame
    public boolean ready(float x, float z);                // the tile under a point is built
}

public final class NavMesh {                               // added to F3-095's
    public int setArea(BoundingBox box, int area);         // returns polygons changed
    public int setEnabled(BoundingBox box, boolean enabled);
}

@PublicApi public record NavTilesChanged(IntArray tiles) {}   // packed tile positions; the array is reused, read it in the handler
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** give movable props a `MeshObstacle`, add `MeshObstacleSystem`; for streamed worlds add a
  `NavStreamer` and call `update(player)` each frame.
- **Names:** "obstacle", "tile", "stream" as in Recast and the engine's ground streaming.
- **Units and conventions:** metres, degrees; tiles as in F3-095.
- **Per-frame calls:** the systems' updates and `NavStreamer.update`; no allocation on our side (inputs pooled for
  the worker: at most as many as tiles in flight).
- **Cost:** `setArea` and `setEnabled` walk the box's polygons (named in their Javadoc); rebuilding is on the worker.
- **Internal state:** the dirty set and pools are private.
- **Misuse:** an obstacle on a solo mesh → `IllegalStateException` ("obstacles need a tiled mesh"); a source that
  fills an input outside its tile's padded bounds → the extra is cut and a warning names the tile once;
  `dropRadius` smaller than `keepRadius` → `IllegalArgumentException`.

## Data model
`MeshObstacle` (component, prefab fields), the dirty-tile set, the streamer's wanted and building sets, the pool of
inputs. `NavTilesChanged` carries packed positions (`tileX << 16 | tileZ`).

## Dependencies
F3-095 to F3-097, `ember.ecs`, `ember.event`, `ember.data`.

## Lifecycle/resource ownership
Systems and the streamer belong to the scene; disposing the scene disposes `NavBuilds` first (dropping work in
flight), then the crowd, then the mesh.

## Error handling
As in the API review. A tile whose rebuild fails keeps its previous data, and the failure is logged with the tile.

## Performance considerations
On the phone (S3-04 final): a rebuilt tile in the mesh at most 0.5 s after its obstacle moved; adding a finished tile
at most 0.5 ms on the main thread; `setArea` over a door's box at most 0.1 ms; streaming at a run of 8 m/s keeps
every tile within 32 m of the player built. Checked in the demo (F3-101).

## Worked example
```java
NavStreamer streamer = new NavStreamer(mesh, groundTiles, builds);
MeshObstacleSystem obstacles = new MeshObstacleSystem(mesh, groundTiles, builds);
// each frame
streamer.update(player.x, player.z);
// a door
mesh.setArea(doorBox, closed ? NavAreas.NONE : NavAreas.DOOR);
```

## Acceptance criteria
1. A box moved into a corridor removes the corridor's polygons under it within 0.5 s (worker in tests: within a set
   number of polls), and a path through it goes round.
2. Closing a door's box makes paths through it fail or go round, and opening it gives them back, without a rebuild.
3. With a streamer following a point along a 300 m line, every tile within `keepRadius` is built when looked at after
   its tile is reached plus a set number of frames, and none beyond `dropRadius` is kept.
4. Agents whose corridor crosses a replaced tile re-plan and still arrive.

## Tests
`MeshObstacleSystemTest` (1, thresholds, removal), `NavMeshAreaSwitchTest` (2), `NavStreamerTest` (3, no double
requests), `CrowdReplanTest` (4).

## Risks/open questions
1. **Rebuild versus tile cache:** S3-04 decides; the tile cache needs an LZ4 library, which would be a new dependency
   for the register.
2. Many obstacles moving at once (explosions) could keep the worker busy; `rebuildsPerSecond` caps it and the newest
   positions win.

## Implementation notes (I3-1030, 2026-12-21)
- `NavMesh.setArea` and `setEnabled`, `MeshObstacle`, `MeshObstacleSystem`, `NavTileSource`, `NavStreamer`,
  `NavTilesChanged`; inside, `TileKeeper`, which the streamer and the obstacles share through their `NavBuilds`: a tile
  is on the worker once at a time, so an older build never replaces a newer one, and streamed tiles come with their
  obstacles cut out.
- **Rebuilt, not the tile cache.** S3-04 found the tile cache cheaper (0.4 ms against 9 ms for a 32 m tile) and
  proposed it, but that proposal is still open. Rebuilding is off the main thread, so the frame does not pay for it, and
  an obstacle is in the mesh after about 20 ms. The cache fails inside the library on 32 m tiles, needs a second form
  of every tile, saved meshes included, and works on the main thread. The component and the system would stay the same
  if the phone needed it after all.
- **Doors stay as they are:** the mesh remembers what was switched and does it again to tiles added later. Otherwise a
  crate beside a shut door would open it. The same box, or one around it, takes the place of the earlier switch.
- **What an obstacle cuts out:** its outline from above, grown by the agent's radius, for ground from which an agent
  would hit it. A box that has tipped over is cut out as it lies. A floor as high as its top stays.
- **Agents:** whenever the mesh changed, the crowd finds goals again in their new tiles, looks each way over to its end
  and has broken ones found anew; Detour itself sees only the next ten polygons. Agents without a way look again, at
  most twice a second each and two a step.
- **Targets where nothing is built yet** are accepted inside the mesh's bounds. The agent goes to the first mesh there
  is on the straight line back from the target, or as near to that as it can.
- Area `NONE` is no ground for any query, whatever its filter includes.

**Good to know**
- `setArea` changes whole polygons: mark a door's box with an area of its own when the mesh is built.
- One who takes the long way round goes on when the short one opens; only broken ways and those without one are found
  anew. Set the target again if it matters.
- A `NavMeshBytes.write` saves doors as they are at that moment.
- The number of tiles a frame limits the source's calls, too. Raise `tilesPerFrame` behind a loading screen and wait
  for `complete()`.
- A `NavBuilds` serves one mesh and one source once a streamer or an obstacle system uses it. The game's own requests
  may go through it as well.

**Checked**
- 32 new tests, 129 in `ember-nav`: `MeshObstacleSystemTest` (criterion 1; the radius kept, turned and fallen boxes,
  small moves, moving while its tile is built, tiles a second, under a bridge, together with a streamer; the mesh is
  the same bytes after an obstacle has gone), `NavMeshAreaSwitchTest` (2, solo and tiled; bridges, links, rebuilt
  tiles), `NavStreamerTest` (3: 300 m at 16 m/s, every tile within 32 m ready at every frame, none kept beyond
  `dropRadius`, none asked for twice; failed tiles, the game's own requests), `CrowdReplanTest` (4: round a blocked
  gap; tiles replaced eight times a second under walkers; waiting at a shut door; targets not built yet),
  `NavChangesBenchmarkTest`.
- Desktop, generated ground of 96 x 96 m with 90 boxes in tiles of 32 m:

| What | Time |
|---|---|
| A crate moved, until its tiles are in the mesh | 16 ms median, 35 to 60 ms worst of 40 |
| `setArea` over 24 polygons | 0.001 ms median |
| A frame with 60 obstacles at rest | 0.002 ms, 16 bytes |

- Not checked: the phone's times, which are F3-101's.

**Deviations**
- `MeshObstacleSystem(World, NavMesh, NavTileSource, NavBuilds)`, and one more constructor each with an `EventBus`
  for it and `NavStreamer`, as `CrowdSystem`: a system needs its world for its family.
- `rebuildsPerSecond`: up to half of them at once, so that an obstacle over the corner of four tiles is there in time.
- `MeshObstacle.offset` added, as `RigidBody` has it; a cylinder's middle is at the entity's position, as there.
- The warning about a source's extra triangles is given once for all tiles, and only for triangles more than half a
  tile outside, since sources that sample a grid always give a little more.
- `NavTilesChanged` is published at once, not queued, because its array is reused.
- Added: `NavStreamer.complete`, `NavMeshSettings.tileMargin` for sources, `NavTilesChanged.pack`, `tileX`, `tileZ`.
