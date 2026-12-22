# Tile maps

![The house of the Tiles demo on a phone, with a wall broken away](img/tiles-house.png)

A **tile map** is a building or dungeon painted on a grid: floors, walls and solid blocks. You say where a wall is; the
corners, ends and crossings follow by themselves. The game draws the pieces in a few draw calls, and makes them solid
for characters, shots and navmeshes.

Try it in **Tiles**: open `map.house`, click the house, press **Tab** and paint. **Tab** goes back, **F5** plays: walk
with **WASD**, click to shoot, break the wall in front of you with **E**. **L** goes to a city of 10 000 cells.

## Build a house, step by step
![The upper storey of a house being painted, the one below darkened](img/tiles-painting.png)

1. Open a map. Press **New tile map** in *Open*, choose a tile set and a name. The tile map stands in the map and opens
   in a tab of its own, with the panel **Tiles**.
2. **7** on the number pad looks from above. Press **Shift + R** and drag: a floor with walls round it. Do it again
   beside it for the next room; the wall between them is shared.
3. Doors and windows: tab **Pieces**, choose `door`, click a wall. The mouse takes the wall nearest to it. **Q** and
   **E** turn the piece.
4. **Page Up** goes one storey up. What is above is hidden, what is below is darkened. Paint the rooms there.
5. Stairs last: **Page Down**, choose `stairs` in *Pieces*, turn them with **Q** and **E**, click. The floor above
   opens over them. Painting that floor again closes it: put the stairs down once more, or erase the floor there.
6. **Page Up** twice and **R** with a floor or roof group: the roof.
7. **Ctrl + S** saves this file, **Tab** goes back to the map, which also wants saving: it holds where the house stands.
   Move and turn it there like any object, with **G** and **R**; it only turns on its foot, and has no scale.

One tile map can stand in several maps, and twice in one. All of them change with it.

## Tools
| Key | Tool |
|---|---|
| **B** | Brush: paints under the mouse |
| **L** | Line. Walls go from corner to corner |
| **R** | Rectangle. With a wall chosen, the walls round it |
| **Shift + R** | Room: a floor with walls round it |
| **F** | Fill: everything alike, as far as walls and other tiles. It needs a closed place |
| **I** | Pick: click a tile to go on with it |
| **C** | Select cells with a box, see below |
| **Ctrl** held | Erases, with every tool that paints |
| **Q**, **E** | Turn the piece, or the part that follows the mouse, by a quarter |
| **Page Up**, **Page Down** | The storey |
| **Tab** | Between the map and its tiles |
| **Ctrl + Z** | One stroke back |

The mouse must be over the scene. Outside tile maps **R**, **F**, **B** and the others keep their usual meaning. All
are in the menu *Tiles*, and can be changed in *Window > Keys*.

**Walls or blocks?** The panel shows them apart.
- **Walls** stand *between* cells and take no room: houses, with a room on each side.
- **Blocks** fill a whole cell up to the ceiling: rock and caves, where what is behind the wall does not matter.

Both may be in one map. If in doubt take walls: doors and windows only go into those.

**By hand or automatic.** A piece from *Pieces* stays as it is when its neighbours change, also when you paint a room
against it. *Back to automatic* in that tab frees what you paint over.

## Copy, turn and keep rooms
![A room copied, turned and put down beside the house](img/tiles-copy.png)

**C**, then drag a box. The tab **Selection** says how many storeys it takes: *from storey*, *to storey*. Then:
- **G** moves it, **Shift + D** copies it. It follows the mouse until a click; **Escape** ends.
- meanwhile **Q** and **E** turn it, **M** mirrors it. Doors and windows turn with it.
- **Ctrl + C**, **Ctrl + V** also go into another tile map; **X** deletes.
- **Save as stamp...** keeps it under a name. The tab **Stamps** puts it down, in any tile map of the project. Stamps
  are in `tilemaps/stamps/`, for the editor only; games do not load them.

The walls round the box belong to it.

## Make a tile set
![The tile set of the demo, with its test area](img/tiles-set.png)

1. Import the models ([assets](assets.md)): FBX, OBJ or glTF.
2. **New tile set** in *Open*, give it a name.
3. **Guess from names...**: write a part of the models' IDs, such as `sm_buildings`, or leave it empty for all. Names
   like `SM_Buildings_Wall_2x3` and the models' sizes say what is a wall, floor, door, window, post or stairs, which
   cell and storey fit most of them, and how each has to be moved to stand in its place.
4. Look at the **test area** in the scene: every role of every group. Correct what is wrong in the panel. The small
   picture beside a piece shows its role: yellow is the piece, grey its neighbours.
5. Name the pieces that you want to put in by hand; only those are in *Pieces*.

A second guess only adds models that the set does not have yet. *Edit set* in the panel *Tiles* opens the set; open tile
maps show its changes at once.

**A door that opens:** make a prefab of the door's leaf, and write its ID as `prefab` of the door piece. It appears in
the middle of the piece, turned like it, in the editor and in the game. The Tiles demo has open doorways only.

The rest of this page is for those who write the files or the game.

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
| `opens` | `true` for stairs: the editor takes away the floor above them (*cuts the floor above*) |
| `prefab` | A prefab that comes with the piece, such as a door's leaf |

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
house.setPiece(3, 1, TileSide.PLUS_X, 0, "door", 0);                          // a piece by its name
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
| Stairs, doors and windows do not show in *Pieces* | They have no name in the tile set |
| Fill does nothing | The place is open somewhere; close its walls, or use **R** |
| `The tile set has no group` (panel) | The set changed a group's name. Name it as before, or choose another *set* |
| A guard does not go through a door | The opening must be wider than twice the navmesh's `agentRadius`, and some more |
