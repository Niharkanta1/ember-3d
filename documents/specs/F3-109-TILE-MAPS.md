# F3-109 — Tile sets and tile maps in games

- Status: Approved 2026-12-22; the way tiles are drawn was settled by spike S3-13 the same day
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
- **Collision:** planar boxes for `ember.collision`, joined along rows; for physics one static body a chunk, a compound of
  boxes,
  or the pieces' own collision meshes where they have them. Stairs and ramps are meshes or slopes.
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
