# F3-109 — Tile sets and tile maps in games

- Status: Implemented 2026-12-22 (approved the same day); the way tiles are drawn was settled by spike S3-13 the same day
- Phase: 7
- Module / package: `ember-core` (new `ember.tiles`, `ember.scene3d`), bridges in `ember-physics`, `ember-nav`
- Depends on: F3-057, F3-104, S3-13
- Tasks: I3-1170
- Requirements: ED-120, 125, 126

## Goal
Buildings and dungeons of thousands of tiles load with a map, are cheap on the phone, and can be walked on, shot at and
found ways through.

## Scope
- **Tile set** (`tilesets/<name>.tileset.json`): cell size (2 m), storey height (3 m), and pieces. Each piece has a
  model, a **role**, a weight, an optional turn and offset, a collider, and a `nav` word.
- **Three kinds of place:**
  - *floor* fills a cell;
  - *wall* stands on an edge between two cells, with posts at corners;
  - *block* fills a cell from floor to ceiling, for solid rock and thick walls.
- **Roles** for auto-tiling: floors `middle, edge, outer-corner, inner-corner, strip, end, single`; walls `straight,
  end, corner, tee, cross, door, window`; blocks as floors. A missing role falls back to `middle` or `straight`.
- **Tile map** (`tilemaps/<name>.tilemap.json`): the tile set, and for each storey the painted cells and edges. A map
  names its tile maps, each with a pose.
- **What is stored:** what the user painted (kind and tile group), a fixed piece and turn if set by hand. The rest is
  worked out by `TileRules`, the same everywhere; variants are chosen from the cell's position.
- **Loading:** cells become chunks of 16 × 16 cells and one storey. Each chunk is one mesh a material (S3-13:
  53 draw calls and 0.7 ms of CPU for 10 000 cells), culled as a whole, casting shadows. `Assets.unload` must make
  instanced groups forget a model, which it does not today (S3-13).
- **Collision:** planar boxes for `ember.collision`, joined along rows; for physics one static body a chunk, a
  compound of boxes, or the pieces' own collision meshes where they have them. Stairs and ramps are meshes or slopes.
- **Navmesh:** `NavLevelInput` takes tiles as ground, walls or areas by their `nav` word, tile by tile.
- **Changing while playing:** `TileMap.set…` marks chunks; at most one is built again each frame. Navmesh tiles follow
  through `NavTileSource`.

## Non-goals
Hexagons, tiles that slope freely, 2D tile maps, animated tiles (place a prefab).

## API sketch
```java
package dev.ember3d.tiles;
@PublicApi public final class TileMap {
    public static TileMap of(Level level, String name);           // null if the map has none of this name
    public int floor(int x, int z, int storey);                   // the tile group, 0 for none
    public void setFloor(int x, int z, int storey, int group);
    public int wall(int x, int z, TileSide side, int storey);
    public void setWall(int x, int z, TileSide side, int storey, int group);
    public int cellX(float worldX); public int cellZ(float worldZ); public int storey(float worldY);
    public Vector3 centre(int x, int z, int storey, Vector3 out);
    public boolean update(long untilNanos);                       // once a frame if tiles are changed while playing
}
```
```json
{ "version": 1, "cell": 2, "storey": 3, "groups": [
  { "name": "stone-floor", "kind": "floor", "pieces": [
    { "role": "middle", "model": "model.floor-2x2", "weight": 4 },
    { "role": "middle", "model": "model.floor-crack" } ] },
  { "name": "stone-wall", "kind": "wall", "collider": "box", "pieces": [
    { "role": "straight", "model": "model.wall" } ] } ] }
```

## API review
- **Happy path:** `LevelLoader.load` draws the tiles and makes their colliders; no call is needed.
- **Names:** cell, storey, group, piece. **Units:** metres; cells as whole numbers; storey 0 on the map's ground.
- **Per-frame calls:** `update` only; no garbage after warming up. **Cost:** `set…` is constant; building a chunk again
  is said in `update`.
- **Misuse:** a model larger than its cell is a warning with its size; an unknown group or model names file and piece.

## Performance
Low-poly tier, 10 000 cells: at most 60 draw calls in view, 1.5 ms of CPU a frame, loading 2 s, 40 MB on the phone.
S3-13 met them with room to spare (9 to 26 MB, 30 ms of loading without files).

## Acceptance criteria
1. The same tile map gives the same pieces and turns on desktop and phone (golden test).
2. A house of two storeys with stairs: the player walks up, walls stop shots and walkers, a guard finds the way up.
3. A wall removed while playing opens the view, the way, and the shots' path within half a second.
4. The budgets above, measured in S3-13's scene.

## Tests
`TileRulesTest` (every role, all turns), `TileMapFileTest`, `TileChunkMeshTest`, `TileColliderJoinTest`,
`NavLevelInputTilesTest`, `TileMapGoldenTest`, an allocation test.

## Risks and open questions
Cell size: the Synty pack has pieces of 1, 2 and 5 units. *Proposed:* 2 m for the first tile set, since 1 m needs four
times the tiles.

## Implementation notes (I3-1170, 2026-12-22)
**How it is built**
- `ember.tiles`: `TileMap` (public), `TileSet` and `TileMapFile` (the files, with a problem for each mistake),
  `TileGrid` (chunks of 16 x 16 cells and one storey), `TileRules` (whole numbers only), `TileSolids` (joined boxes and
  triangles), `TileSystem` (releases the models when a scene ends).
- A tile map file holds rows of letters, so that git shows and merges changes. Maps name tile maps under `tiles`
  (map version 4).
- `Assets.createModel(id, copies, oneMaterial)` merges placed models into one, a mesh for each material and vertex
  layout. Each chunk gets a new model under a new id; the old one is unloaded after the change.
- **The fault found by S3-13:** `Assets.unloads()` counts unloaded models. Instanced groups and record batches look
  again when it changes and start anew only if the model is another one.
- **Physics:** `RigidBody.Shape.BOXES`, boxes and triangles as one static body, given through
  `LevelWord.applySolid`, so that `ember-core` knows nothing of physics.
- **Navmesh:** `NavLevelInput` reads a level's tile maps as they are at the time, and its `version` changes with them.
- **Demo:** `demos/demo-tiles`: the house of criterion 2, and the 10 000 cells of S3-13. Its pieces are made by
  `make_tiles.py`.

**Deviations**
- `level.tiles(name)` and `level.tileMaps()` instead of `TileMap.of(level, name)`: `ember.scene3d` uses `ember.tiles`,
  and packages have no cycles.
- `cellX` and `cellZ` take both x and z, as maps can be turned.
- `update` makes at least one chunk and goes on until its deadline, not one a frame at most.
- More API than sketched: `TileMap.read`, `place`, `release`, `solids`, `version`, `waiting`, `group`, `groupName`,
  `asset`, `cellSize`, `storeyHeight`.
- Pieces with the collider `mesh` are solid for physics and navmeshes, not for planar collision.
- A post whose role is missing is not drawn; a straight wall in its place would be wrong.
- The named tests are in three classes: `TileRulesTest`, `TileMapTest` (files, chunk meshes, joined colliders, golden
  file, allocation) and `NavLevelInputTilesTest`.
- The editor keeps tile maps and does not show them before the tile builder (F3-110).

**Measured** on the phone (RMX3461, release build), 10 000 cells

| What | Limit | Result |
|---|---|---|
| Draw calls | 60 | 28 |
| CPU a frame, above an empty scene | 1.5 ms | 1.2 to 1.4 ms at the full clock, worked out as in S3-13; its own scene gave 1.2 to 1.3 ms in the same hour, against 0.7 ms then |
| Loading, files read already | 2 s | 0.2 to 0.4 s; bodies 7 ms, navmesh input 60 ms |
| Memory of the process | 40 MB | 35 to 37 MB more, with the physics library |
| Making a changed chunk again | - | 2.8 ms, 95% below 3.9 ms |

**Checked**
1. The pieces of the city give the same number, `2b2c3568`, on the desktop (`HouseTest`) and the phone; the golden file
   covers every role on the desktop.
2. and 3. `HouseTest`: up the stairs, stopped by walls, the guard up and down; a wall taken away opens shot, sight and
   way within half a second. On the phone a wall was broken and walked through, and the guard was seen on the stairs.
4. The table above. CPU time and memory are near their limits.

**Found on the way:** closing a project whose environment effects had been timed failed on the desktop (`GpuTimes`,
from I3-1155); fixed. `yard.map.json` is stored as the editor writes it, which `runChecks` compares.

**Under load:** `HouseTest` measures real time; once, with all modules tested side by side, the navmesh took 1.07 s
instead of below 0.5 s. Alone it passes.

**Not checked:** several materials in one tile set on the phone, and tile maps in generated worlds (`kit.procgen`).

**Later (F3-110, 2026-12-23):** pieces may have `prefab` and `opens`; `TileMap.setPiece` and `prefabs`; the editor shows
and paints tile maps.
