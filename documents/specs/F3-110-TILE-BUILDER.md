# F3-110 — The tile builder

- Status: Approved 2026-12-22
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
