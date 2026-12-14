# F3-035 — Room modules

- Status: Implemented (I3-400, 2026-12-14; spec approved by the developer 2026-12-14, open questions taken as
  proposed)
- Phase: 3
- Module / package: `ember-core` (`dev.ember3d.scene3d`)
- Depends on: ADR3-006 (room modules from Blender, sockets, a cell size per game), F3-021 (level loading),
  F3-023 (colliders on level nodes), spike S3-08 (consequence 5: modules describe themselves in their glTF)
- Tasks: I3-400

## Goal
Let a room authored in Blender say what the generator needs to place it: its footprint on the game's grid, its role
and its door sockets, read from the same glTF file that is loaded as its geometry. Blender is the one source of truth;
the generator (I3-420), sector streaming (I3-430) and the add-on (I3-410) all read or write this one description.

## Scope
- **A room module is a `model` asset** (a `.gltf` or `.glb` file in the manifest), loaded and drawn as a level
  (F3-021). Two kinds of node make it a module, both with flat custom properties (glTF `extras`), as F3-021's other
  markers:
  - **One room node** (any node, usually an empty at the origin) with:
    - `room`: the role, a free string the generator's rules name (`"start"`, `"normal"`, `"boss"`, `"treasure"`,
      ...); required;
    - `width`, `depth`: the footprint in cells along +X and +Z; whole numbers from 1 to 16; required;
    - `weight`: how often the generator picks it among modules of its role; a number above 0; default 1;
    - `tags`: optional, comma-separated words for rules (`"cave, small"`).
  - **Socket nodes**, each with `socket` = a tag (`"door"`, `"door.small"`, ...): a place where a door joins this
    room to a neighbour. Optional `width` in metres (default 0: unspecified). The node's position must be the middle
    of an outer cell edge, and its +Z must point out of the room. From those two, the module knows each socket's cell
    and side; the author never types them.
- **The grid convention** (written into the guide's room authoring rules):
  - the module's origin is the centre of its cell (0, 0); cell (i, j) is centred at (i × cell, 0, j × cell), so the
    footprint spreads along +X and +Z from the origin;
  - sides are numbered 0 = +Z, 1 = +X, 2 = -Z, 3 = -X;
  - the cell size is the game's (`RoomModules(assets, cellSize)`); a socket within 5 cm of an edge's middle and
    within 10° of facing out counts as on it.
- **`RoomModules`** reads modules from loaded model assets, checks them, and caches each one by asset ID:
  `get(assetId)` returns a `RoomModule`; `invalidate(assetId)` and `clear()` drop cached ones (after hot reload).
- **`RoomModule`**: the asset ID, role, width, depth, weight, tags and sockets (`RoomSocket`: cell x, cell z, side,
  tag, width, node name), plus `socketAt(cellX, cellZ, side)`.
- **`RoomGrid`**: the arithmetic every user of modules needs, so the generator, streaming and tests agree:
  - a cell offset (i, j) turned by quarter turns about +Y (right-handed: +Z goes to +X), and a side turned the same
    way; the opposite side; the cell step of a side;
  - `placement(cellX, cellZ, quarterTurns, cellSize, out)`: the `Matrix4` to pass to `LevelLoader.load` for a
    module whose cell (0, 0) sits on grid cell (cellX, cellZ), turned;
  - `socketPose(module, socket, cellX, cellZ, quarterTurns, cellSize, outPosition)` returning the world side: where a
    door, cap or exit goes.
- **Loading** stays `LevelLoader.load(world, assetId, RoomGrid.placement(...))`. The room node and socket nodes
  become marker entities with `Transform` and `LevelNode` as F3-021 already does for nodes with properties, so a game
  finds a socket's entity by node name (`level.find("socket-2")`).
- **Errors:** every problem of a module is collected with the asset and node name and thrown together as a
  `RoomModuleException` by `get` (a broken module is an authoring mistake, not a runtime condition):
  - no room node, or more than one;
  - a missing or invalid `room`, `width`, `depth` or `weight`;
  - a socket not on the middle of an outer cell edge, not facing out, with an empty tag, or two sockets on one edge;
  - the asset is not a loaded model (`IllegalArgumentException`, as `LevelLoader`).
- **Tests and test rooms:** hand-written glTF rooms in `ember-core`'s test resources (`assets-test/rooms/`), as
  F3-021's test levels.

## Non-goals
- **Placing modules and joining sockets:** the generator (I3-420, `kit.procgen`). This spec gives it the data and the
  grid arithmetic only.
- **Streaming, doors, caps and exits as game objects:** I3-430 and I3-450.
- **The Blender add-on:** I3-410 writes these properties; until then they are typed in Blender's Custom Properties
  panel, as for F3-021.
- **Checking a room's geometry against its footprint** (walls inside the cells, door gaps at the sockets): the
  add-on's checks (I3-410) may do this in Blender; the runtime trusts the geometry.
- **Non-rectangular footprints** (L-shaped rooms). A rectangle of cells keeps placement simple; an L-shaped room can
  be two modules later if needed.
- **Vertical layouts** (rooms above rooms): the grid is flat, as the first game (ADR3-009).

## User-facing behaviour
In Blender, an author builds a 24 x 12 m room for a 12 m grid:
- an empty `room` at the origin (the centre of the room's left cell) with custom properties `room` = `normal`,
  `width` = 2, `depth` = 1;
- an empty `door-west` at (-6, 0, 0) turned to face -X, with `socket` = `door`, `width` = 3;
- an empty `door-north` at (12, 0, -6) facing -Z, with `socket` = `door`.

```java
RoomModules modules = new RoomModules(context.assets(), 12f);
RoomModule hall = modules.get("room.hall");          // role "normal", 2 x 1 cells, 2 sockets
RoomSocket west = hall.socketAt(0, 0, RoomGrid.MINUS_X);

Matrix4 placement = RoomGrid.placement(3, 5, 1, modules.cellSize(), new Matrix4());   // cell (3, 5), turned 90°
Level level = new LevelLoader(context.assets(), context.prefabs()).load(world(), hall.asset(), placement);
```

## API sketch
```java
package dev.ember3d.scene3d;

/** Reads room modules from loaded model assets (ADR3-006) and caches them by asset ID. */
@PublicApi public final class RoomModules {
    public RoomModules(Assets assets, float cellSize);       // cellSize > 0, metres
    public float cellSize();
    /** @throws RoomModuleException with every problem; IllegalArgumentException if not a loaded model */
    public RoomModule get(String modelAssetId);
    public void invalidate(String modelAssetId);              // after the asset reloads
    public void clear();
}

@PublicApi public final class RoomModule {
    public String asset();
    public String role();
    public int width();                                       // cells along +X
    public int depth();                                       // cells along +Z
    public float weight();
    public List<String> tags();                               // unmodifiable
    public int socketCount();
    public RoomSocket socket(int index);                      // in file order
    public RoomSocket socketAt(int cellX, int cellZ, int side);   // null if none
    public boolean hasTag(String tag);
}

@PublicApi public record RoomSocket(int index, int cellX, int cellZ, int side, String tag, float width, String node) {}

/** The room grid's arithmetic: cells, sides and quarter turns about +Y. */
@PublicApi public final class RoomGrid {
    public static final int PLUS_Z = 0, PLUS_X = 1, MINUS_Z = 2, MINUS_X = 3;
    public static int stepX(int side);                        // 0, 1, 0, -1
    public static int stepZ(int side);                        // 1, 0, -1, 0
    public static int opposite(int side);
    public static int turnSide(int side, int quarterTurns);
    public static int turnX(int i, int j, int quarterTurns);  // cell offset turned
    public static int turnZ(int i, int j, int quarterTurns);
    public static Matrix4 placement(int cellX, int cellZ, int quarterTurns, float cellSize, Matrix4 out);
    /** Writes the socket's world position (on the edge, y 0); returns its world side. */
    public static int socketPose(RoomSocket socket, int cellX, int cellZ, int quarterTurns, float cellSize,
            Vector3 outPosition);
}

@PublicApi public final class RoomModuleException extends RuntimeException { public List<String> problems(); }
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Happy path:** one constructor with the game's cell size, one `get` per module; loading is F3-021's call with a
  `RoomGrid.placement`.
- **Names:** room, socket, cell, side, footprint (width and depth), role: the words of ADR3-006 and of level design.
  "Quarter turns" rather than degrees, because only four turns fit a grid.
- **Units and conventions:** metres for the cell size and socket width; cells and sides are integers; Y up; a turn is
  right-handed about +Y, like `Transform` yaw.
- **Per-frame calls:** none needed. `RoomGrid` methods are static, allocate nothing and may be called per frame;
  `get` is a cached lookup after the first call.
- **Cost:** reading a module is linear in its nodes (the node list F3-021 already reads); done once per asset.
- **Internal state:** `RoomModule` is immutable; `tags()` is unmodifiable; no gdx-gltf type appears.
- **Misuse:** a cell size of 0 or less, a negative or unknown side, an unloaded asset: `IllegalArgumentException`
  with the value. A broken module: `RoomModuleException` listing every problem with the node name.

## Data model
- Node properties (glTF `extras`, flat keys, as F3-021):

  | Node | Key | Type | Required | Default |
  |---|---|---|---|---|
  | room | `room` | string, not empty | yes | — |
  | room | `width`, `depth` | whole number 1–16 | yes | — |
  | room | `weight` | number > 0 | no | 1 |
  | room | `tags` | string, comma-separated | no | none |
  | socket | `socket` | string, not empty (the tag) | yes | — |
  | socket | `width` | number ≥ 0, metres | no | 0 |

- No new components and no change to the component schema: the room and socket nodes keep their properties in
  `LevelNode.properties` when loaded, as any marker.
- The key `width` means cells on the room node and metres on a socket node; both are read only from their own kind of
  node.

## Dependencies
- `ember.scene3d` uses `assets.internal.ModelNodes` (the node list with extras and local transforms, as
  `LevelLoader`), libGDX `Matrix4`, `Vector3` and `JsonValue`. Allowed by rule 4; no new package dependency.
- No new libraries.

## Lifecycle/resource ownership
- `RoomModules` holds plain data (one `RoomModule` per asset ID), no GL or asset references. The model asset belongs to
  the asset manager as before.
- After a hot reload of a module's file the game calls `invalidate(id)` (a dev-only path); `demo-world` (I3-470) does
  so from `onAssetReloaded`.

## Error handling
- See "Scope, Errors". Messages name the asset and node, for example
  `room.hall, node "door-north": socket is 0.40 m from the middle of the nearest outer edge (cell 1, 0, side -Z)` or
  `room.hall: no node has the "room" property`.
- Problems are thrown together after reading the whole file, so an author sees all mistakes at once (F3-021's strict
  rule). There is no lenient mode: a broken module cannot be placed safely.

## Performance considerations
- One read per module; the first game has tens of modules, each with tens of nodes: well under a millisecond each.
- `RoomGrid` is integer arithmetic plus one matrix; it is used by the generator in loops (S3-08 generated a sector in
  under a millisecond on the phone with the same arithmetic).

## Worked example
A 2 x 1 hall on a 12 m grid, sockets west of cell (0, 0) and north of cell (1, 0):
- `door-west` at (-6, 0, 0), facing -X → cell (0, 0), side 3 (`MINUS_X`);
- `door-north` at (12, 0, -6), facing -Z → cell (1, 0), side 2 (`MINUS_Z`).

Placed at grid cell (3, 5) turned once (90°, +Z to +X):
- its cells (0, 0) and (1, 0) land on (3, 5) and (3, 4) (`turnX(1, 0, 1) = 0`, `turnZ(1, 0, 1) = -1`);
- `door-west` now faces side `turnSide(3, 1) = 0` (+Z); its world position is the +Z edge of cell (3, 5): (36, 0, 66);
- `door-north` faces `turnSide(2, 1) = 3` (-X), on the -X edge of cell (3, 4): (30, 0, 48).

## Acceptance criteria
1. A module's role, width, depth, weight and tags are read from its room node, with the defaults above.
2. Each socket's cell and side are derived from its node's position and facing, for every side and for multi-cell
   rooms; tag, width and node name are kept, in file order.
3. Each problem in "Scope, Errors" is reported with the asset and node name, all of them in one
   `RoomModuleException`; a non-model or unloaded asset throws `IllegalArgumentException`.
4. `get` caches; `invalidate` and `clear` make the next `get` read the file again.
5. `RoomGrid`: turning cells and sides for 0 to 3 quarter turns (and negative or larger turns, taken modulo 4),
   opposite sides and steps; `placement` and `socketPose` agree with the worked example and with where
   `LevelLoader.load` puts the socket node's entity for every turn.
6. Loading a module with `LevelLoader` and a `RoomGrid.placement` puts the room and socket marker entities where
   `socketPose` says (to 1 mm).
7. No allocation in `RoomGrid` methods (a test measures it, as `DecalsTest` does).
8. `gradlew check` passes (architecture rules included).

## Tests
- `RoomModulesTest` (headless, test rooms in `assets-test/rooms/`: a 1 x 1 room with four sockets, a 2 x 1 hall
  turned in the file, and a broken room with every kind of problem): criteria 1–4.
- `RoomGridTest`: criteria 5 and 7, including every turn of the worked example.
- `RoomLoadingTest` (headless, with `LevelLoader`): criterion 6.

## Risks/open questions
1. **Self-described modules instead of a `modules.json` beside them** (S3-08 consequence 5, approved): one file per
   room, nothing to keep in step. The cost is reading the node list once per module at start; the generator never
   touches GL. **Proposed: as approved.**
2. **The room node's `width` key against the socket's `width` (metres):** the same key with two meanings on two
   kinds of node. The alternative, `cellsX`/`cellsZ`, is less natural to type in Blender. **Proposed: `width` and
   `depth` on the room node, `width` on sockets, documented.**
3. **Sockets derived from position rather than typed** (`cell`, `side` properties): authors cannot get them out of
   step with the geometry, and the add-on can snap them. A socket placed slightly wrong is reported with its distance.
   **Proposed: derive.**
4. **Tolerances (5 cm, 10°):** wide enough for hand placement in Blender, narrow enough to catch a socket on the
   wrong edge. **Proposed: fixed constants, revisited if authors hit them.**
5. **Footprint limit 16 x 16 cells:** guards against typos (`width` = 120); the first game's rooms are 1–2 cells.
   **Proposed: 16.**

## Implementation notes (2026-12-14, I3-400)
- **Classes** in `ember.scene3d`: `RoomModules`, `RoomModule`, `RoomSocket` (a record), `RoomGrid` and
  `RoomModuleException`, as in the API sketch. The tolerances and the footprint limit are public constants
  (`RoomModules.SOCKET_TOLERANCE`, `SOCKET_ANGLE`, `MAX_CELLS`).
- **Reading sockets:** each node's pose in the file is its chain of local transforms (no placement). A socket is
  matched to the nearest middle of an outer cell edge; if that is more than 5 cm away the problem gives the distance
  and the edge, otherwise its +Z (projected on the ground) must be within 10° of that side's outward direction. A
  socket on an inner edge is therefore reported as far from the nearest outer edge.
- **Order of checks:** the room node is read first; when its footprint is invalid, the sockets' tags and widths are
  still checked but their edges are not (they cannot be), so fixing the room node can bring out more problems. A
  file without any room node reports only that.
- **Messages** quote text values, for example `"depth" must be a whole number of cells from 1 to 16 (was "two")`.
- **Test rooms** are generated, not hand-written: `demos/demo-empty/make_room.py rooms <folder>` writes
  `room-cross`, `room-hall`, `room-bad` and `room-bad-sockets` into `ember-core`'s `assets-test/rooms/`, like the
  F3-021 test levels.
- **Deviations:**
  - The loading test (criterion 6) is in `RoomModulesTest`, not a separate `RoomLoadingTest`: it needs the same
    assets. It also checks that each socket marker's +Z points out through its world side.
  - `RoomModule.toString()` added, for logs.
- **Tests:** `RoomGridTest` (6) and `RoomModulesTest` (10) pass, with `LevelLoaderTest` (15) unchanged and passing.
  `gradlew check --continue` ran 949 tests with one failure, `ParticlesAllocationTest` (752–896 bytes allocated over
  1000 frames). It fails the same way on the last commit (`2367b0b`, run in a temporary worktree), so it was already
  failing before this change and is not from it; every other task passed.
