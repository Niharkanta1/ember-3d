# F3-110 — The tile builder

- Status: Implemented 2026-12-23 (approved 2026-12-22)
- Phase: 7
- Module / package: `ember-editor`
- Depends on: F3-107, F3-109
- Tasks: I3-1180
- Requirements: ED-120 to 124, 127, 128

## Goal
A furnished house in a few minutes: paint floors and walls, and the corners take care of themselves.

## Scope
- **Tile mode** (Tab, with a tile map selected): the palette of the tile set with thumbnails, the storey, the tool.
- **Tools:** brush (B), line (L), rectangle (R draws the floor, Shift + R the floor with walls round it), fill (F),
  erase (hold Ctrl), pick (I). R and F have these meanings only in tile mode.
- **Auto-tiling** by F3-109's rules, shown while drawing, before the button is let go.
- **By hand:** a piece picked in the palette's *Pieces* tab is set as it is and stays (ED-123); `Q` and `E` turn it;
  *Back to automatic* frees it.
- **Storeys:** Page Up and Page Down; storeys above are hidden, those below dimmed. Stairs join two and cut the floor
  above.
- **Doors and windows:** clicking a wall puts the opening and the group's prefab (a door that opens) into the map.
- **Selection of cells:** a box over cells and storeys; move, copy, turn by quarter turns, mirror, delete; *Save as
  stamp* keeps it in the project for later.
- **Tile set editor:** groups, pieces, roles with a picture of each role, weights, colliders. *Guess from names* fills a
  set from model names such as `SM_Buildings_Wall_2x3`, for the user to correct. A test area shows all roles.

## Non-goals
Modelling pieces; converting glTF levels to tiles.

## Design sketch
```java
final class TileMapDocument extends Document { void paint(TileStroke stroke); }   // one edit a stroke, cells only
record TileStroke(int storey, TileKind kind, int group, IntArray cells, boolean erase) {}
interface TileTool { void begin(TileHit at); void drag(TileHit at); TileStroke end(); }
```
The pointer meets the storey's plane or a wall under it; `TileHit` holds the cell and the nearest side.

## Performance
A stroke is seen within 33 ms on a map of 10 000 cells (only touched chunks are built again); undo within 50 ms.

## Acceptance criteria
1. A house of two storeys with 6 rooms, doors, windows, stairs and a roof is built with these tools only.
2. A wall erased from a corner turns its neighbours into ends, and undo brings all back.
3. Pieces set by hand stay when neighbours change.
4. A room copied, turned and pasted has its doors at the right sides.
5. The first tile set is made from the Synty pack in the editor.

## Tests
`TileStrokeTest` (line, rectangle, fill), `TileMapEditTest` (round trip), `TileSelectionTest` (turn, mirror),
`TileSetGuessTest`, `StairsCutTest`, and a scripted run that builds a house.

## Risks and open questions
Walls on edges and blocks in cells mixed in one set may confuse. *Proposed:* the palette shows them apart; the guide
says when to take which.

## Implementation notes (2026-12-23)
- **Where:** `dev.ember3d.devtools.internal.editor`: `TileState` (the painted tiles, unchanging, shared by chunk),
  `TileMapDocument`, `TileShapes` and `TileStroke` (what a stroke paints), `TilePart` (copied, turned, mirrored),
  `TileMapEditor` (tools and the panel *Tiles*), `TileView` (shown by the game's own `TileMap`); `TileSetDocument`,
  `TileSetEditor`, `TileSetGuess`.
- **A tile map is a file and a tab of its own**, shown at its place in the map it was opened from. In a map it is an
  object of the kind `tiles`, with a position and a turn.
- **Core:** `TileMap.setPiece`, `TileMap.prefabs`; a tile set's piece may have `prefab` and `opens`. Prefabs of pieces
  appear with the tiles, stay while the piece stays, and go with it.
- **Guide:** `guide/editor/tiles.md`.

**Deviations**
- The code is in `ember-devtools`' editor package, where the other documents are, not in `ember-editor`.
- A door's prefab hangs on the piece in the tile set and appears where the piece stands. It is not written into the map
  as an object: it follows when the piece is moved, turned or replaced.
- Added: the key **C** (select cells), **M** (mirror), and a tool of its own for *Room*.
- Stamps are files in `tilemaps/stamps/` outside the manifest, as games do not need them.
- Painting the floor above stairs again closes the opening; the guide says so.
- The test area is shown without the environment's fog.
- `TileStroke` is the choice that is painted (group, piece, turn) and gives the new state; there is no `TileTool`.

**Measured** (desktop, 10 000 cells more in the open tile map, worst of 20 strokes): changing the tiles and making the
chunk again takes 1.0 to 1.4 ms, undo 1.0 to 3.2 ms. A frame comes on top. Limits: 33 and 50 ms.

**Checked**
1. `runChecks -Ppart=tiles` builds the house with mouse and keys in 19 strokes: two storeys, six rooms, five doors, five
   windows, stairs, a roof; saves it, and checks every criterion below in the window.
2. The wall is erased from its corner and undo gives the same file. Ends and corners: `TileRulesTest` (F3-109).
3. `TileMapEditTest`, `TileStrokeTest`.
4. `TileSelectionTest` and the scripted run: copied, turned, put down, both doors at the right sides.
5. `runChecks -Ppart=guess -Pguess=sm_buildings` with 80 building models of the Synty pack, imported for the run only:
   a set of 2 m cells without problems, and the same house with it. The set needed no correction. Nothing of the pack
   is in git; imports into `synty/` folders of all demos are ignored now.

**Not checked:** a door's prefab in a demo (only in `TileMapTest`; the Tiles demo has open doorways), the panels by
hand, and tile maps painted here on the phone.
