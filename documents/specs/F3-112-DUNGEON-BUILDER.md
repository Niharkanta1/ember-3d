# F3-112 — The dungeon builder

- Status: Approved 2026-12-22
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
