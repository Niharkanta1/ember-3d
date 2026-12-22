# F3-112 — The dungeon builder

- Status: Implemented 2026-12-23 (I3-1200)
- Phase: 7
- Module / package: `ember-editor`
- Depends on: F3-110, F3-111
- Tasks: I3-1200
- Requirements: ED-140 to 145

## Goal
A dungeon drawn by hand, thrown by seed, or both: throw one, keep the good rooms, throw the rest again, then finish it
as an ordinary map.

## Scope
- **Plan view:** a flat picture from above with rooms as coloured boxes by role, corridors, doors, keys and arrows for
  stairs; the 3D view beside it follows.
- **By hand:** drag a rectangle for a room, add or take cells to shape it; drag from room to room for a corridor; click
  an edge for a door; choose roles, locks and names in the Inspector.
- **By seed:** a panel for the rules with sliders, the seed, *Generate*, *Next seed*, and back and forward through the
  seeds tried.
- **Keep:** a room that is pinned stays where it is, with its shape, role and contents, while the rest is generated
  round it (ED-143).
- **Checks** run after every change; each problem is a line that shows its room.
- **The way through** is drawn: from the start past keys to the boss, with its length.
- **Contents** by table (enemies, loot, props), thrown again for one room or for all.
- **Turn into a map:** writes the tile map and objects, grouped by room (F3-104). From then on it is edited as any map.
  The layout is kept beside it (`dungeons/<name>.layout.json`); generating again asks before it overwrites work done
  afterwards.
- **Preview:** a layout can be played at once, without turning it into a map.

## Non-goals
Merging later changes by hand into a new throw.

## Design sketch
```java
final class DungeonDocument extends Document { DungeonLayout layout(); void replace(DungeonLayout next, String name); }
DungeonLayout DungeonGenerator.generate(long seed, DungeonLayout pinned);        // null: nothing is kept
```

## Performance
A new throw of 40 rooms is seen in the plan within 50 ms and in 3D within 1 s.

## Acceptance criteria
1. A dungeon of 10 rooms is drawn by hand, checked, turned into a map and played.
2. With three rooms pinned, 100 seeds keep them exactly and stay valid.
3. A room without a door is reported, and the line shows it.
4. After *Turn into a map*, tiles and objects are edited, saved and undone as usual.

## Tests
`DungeonDocumentTest`, `PinnedRoomsTest` (100 seeds), `LayoutToMapTest` (the map equals the played build), a scripted
run with pictures.

## Risks and open questions
Generating round pinned rooms can fail more often. *Proposed:* after 16 tries the panel names the rule in the way.

## Implementation notes (I3-1200, 2026-12-23)
- **Kit:** `DungeonEdit` (rooms, cells, corridors, doors, stairs, locks, keys, contents by hand), `DungeonFile` (a
  layout in a file), `DungeonGenerator.generate(seed, from, keep)`, `DungeonCheck.way`, `DungeonBuilder.paint`. The
  generator and `DungeonEdit` share `DungeonPlan`; dungeons without kept rooms are the same as before (the golden
  numbers hold).
- **Editor:** `DungeonDocument`, `DungeonEditor` (panel and scene), `DungeonPlanView`, `DungeonToMap`.
- **Demo:** `demo-tiles` plays a dungeon's ID, and takes keys and opens gates in maps made from dungeons (`Gates`).
- **Guide:** `guide/editor/dungeons.md`.

**Deviations**
- The layout is in the rules' own file under `"layout"`, not in `<name>.layout.json`: one file to open, undo and save,
  and a game can use a drawn dungeon directly. It is only there once something was drawn or pinned.
- Choosing a role, lock or name is in the Dungeon panel, not in the Inspector, as for tile sets.
- A dungeon with rooms that cannot be reached can still be played and turned into a map; its problems are shown.

**Measured** (desktop, the crypt's rules): a new seed is in the plan after 5.7 ms and built after 8 ms (limits 50 ms and
1 s, for 40 rooms).

**Checked**
1. `runChecks -Ppart=dungeon`: ten rooms on two storeys drawn, checked, played, turned into a map and played.
2. `PinnedRoomsTest`: 100 seeds keep three rooms, one of them with a shape of its own.
3. The same run: the room without a door is a line in the panel, and has a red frame in the plan.
4. The same run: a room deleted from the map, saved, undone and saved again. `LayoutToMapTest`: 12 crypts have the
   cells, walls, chunks and objects of the played build.

Not checked on the phone.
