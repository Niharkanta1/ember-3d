# Tile maps

![The house of the Tiles demo on a phone, with a wall broken away](img/tiles-house.png)

A **tile map** is a building or dungeon painted on a grid: floors, walls and solid blocks. The game chooses the pieces,
draws them in a few draw calls, and makes them solid for characters, shots and navmeshes.

**Painting them in the editor comes with the tile builder (I3-1180).** Until then tile maps are written as text, as below.
The editor treats a map that has them like this:
- it opens, changes and saves the map, and **keeps** its tile maps;
- it does **not show** them in the scene; **F5** plays the map with them;
- faults in a tile file are listed with the map's other problems.

Try it in **Tiles**: open `map.house` and press **F5**. Walk with **WASD**, click to shoot, and break the wall in front
of you with **E**. The guard walks between the floors, and comes through a new gap when it sees you. **L** goes to a
city of 10 000 cells.

## 1. The pieces: a tile set
`tilesets/stone.tileset.json`, in the manifest as type `json`:
```json
{ "version": 1, "cell": 2, "storey": 3, "material": "material.tiles", "groups": [
  { "name": "floor", "kind": "floor", "pieces": [
    { "role": "middle", "model": "model.floor", "weight": 4 },
    { "role": "middle", "model": "model.floor-cracked", "turn": "any" } ] },
  { "name": "wall", "kind": "wall", "pieces": [
    { "role": "straight", "model": "model.wall" },
    { "role": "corner", "model": "model.post" },
    { "role": "door", "name": "door", "model": "model.door", "collider": "mesh" } ] } ] }
```
| Key | Means |
|---|---|
| `cell`, `storey` | The side of a cell and the height of a storey, in metres: 2 and 3 if left out |
| `material` | One material for all pieces: fewest draw calls. Left out, each piece keeps its own |
| `kind` | `floor` fills a cell, `wall` stands between two cells, `block` fills a cell to the ceiling |
| `collider` | `box` (the usual), `mesh` (the model itself: stairs, doors, windows) or `none` |
| `nav` | For navmeshes: `walk` (floors), `block` (walls and blocks), `ignore`, or an area such as `water` |
| `thickness`, `height` | Of the boxes: 0.2 m, and the storey's height |
| `weight` | How often a piece is taken where several fit |
| `turn`, `offset` | Turns and moves the model. `"turn": "any"` turns it by chance where that fits |
| `size` | In cells, for a piece meant to be larger than one, such as stairs: `[1, 2]` |

**Roles.** A piece is modelled as it stands at turn 0; the game turns it.

| Role | At turn 0 |
|---|---|
| `middle` | Has neighbours all round. Every floor and block group needs one |
| `edge` | Open towards +Z |
| `outer-corner` | Open towards +Z and +X |
| `inner-corner` | Only the cell between +Z and +X is missing |
| `strip`, `end`, `single` | Runs along Z; goes on towards -Z only; stands alone |
| `straight`, `door`, `window` | Along X, the front to +Z. Every wall group needs a `straight` |
| `end`, `corner`, `tee`, `cross` of walls | A post where walls end or meet: a wall to +X; to +Z and +X; all but -Z; all four |

A floor or block without one of these takes `middle`. A post that is missing is not drawn.

## 2. The cells: a tile map
`tilemaps/house.tilemap.json`, also type `json`. A letter stands for a group, a dot for nothing:
```json
{ "version": 1, "set": "tileset.stone", "groups": { "f": "floor", "w": "wall" }, "storeys": [
  { "storey": 0, "x": 0, "z": 0,
    "cells":   ["fff", "fff"],
    "walls-x": ["www", "...", "www"],
    "walls-z": ["w..w", "w..w"],
    "fixed":   [{ "x": 1, "z": 2, "wall": "x", "piece": "door" }] } ] }
```
- Each row is one step further towards +Z, each letter one towards +X. `x` and `z` say where the first letter is.
- `walls-x` run along X, on the -Z side of their cell; `walls-z` run along Z, on the -X side.
- `fixed` puts in a piece by its name, for doors and windows, turned by `"turn": 180` if you like.

## 3. Into a map
```json
{ "version": 4, "objects": [], "tiles": [
  { "name": "house", "map": "tilemap.house", "position": [10, 0, 20], "rotation": 90 } ] }
```
A map with `tiles` needs `"version": 4`; the editor writes that itself when it saves one.

## In the game's code
Loading the map is enough. To change tiles while playing:
```java
TileMap house = level.tiles("house");
house.setWall(house.cellX(x, z), house.cellZ(x, z), TileSide.PLUS_X, 0, 0);   // 0: no wall
house.update(System.nanoTime() + 2_000_000L);                                 // every frame
```
A navmesh follows by itself if it is built by a `NavStreamer` from a `NavLevelInput`.

## When something is wrong
| Message or sight | What to do |
|---|---|
| `the letter 'z' is not in "groups"` | Name the letter in the tile map's `groups` |
| `is a wall and belongs on an edge` | Move it from `cells` to `walls-x` or `walls-z` |
| `is no loaded model` | The piece's model is missing in the manifest, or its group is not loaded |
| `is larger than its place` (log) | The model does not fit the cell. Say `size` if that is meant |
| A guard does not go through a door | The opening must be wider than twice the navmesh's `agentRadius`, and some more |
