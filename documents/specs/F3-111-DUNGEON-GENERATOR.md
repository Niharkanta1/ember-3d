# F3-111 — The dungeon generator

- Status: Implemented 2026-12-23 (I3-1190)
- Phase: 7
- Module / package: `kit-gameplay` (`kit.procgen`)
- Depends on: F3-109; stands beside the sector generator (F3-038), which is unchanged
- Tasks: I3-1190
- Requirements: ED-141, 144 to 147

## Goal
From a seed and rules, a dungeon with rooms, corridors, stairs, doors, keys and contents: the same on every device, for
the editor and for games that make one while running.

## Scope
- **Rules** (`dungeons/<name>.dungeon.json`): size in cells, storeys, number and size of rooms, corridor width, share of
  loops, roles with how many and where (start, boss, treasure, shop, locked), rooms made by hand to use, contents by
  role, the tile groups.
- **Steps**, each on whole numbers with one random stream of its own, so that changing one does not change the others:
  1. place rooms without overlap, with a border;
  2. join them by the shortest tree, then add loops by the share asked for;
  3. dig corridors with a search that prefers straight ways and existing corridors;
  4. stairs between storeys, at least one way up and one down;
  5. roles by distance from the start: the boss far, treasure off the main way;
  6. locks: a key lies in a part that is reached without it;
  7. contents by the role's table and the room's area.
- **`DungeonLayout`:** rooms, corridors, doors, stairs, keys, contents: data without entities.
- **`DungeonCheck`:** unreachable rooms, a key behind its own door, missing roles, doors on corners. Used by the
  generator (it tries again, up to 16 times) and by the editor.
- **`DungeonBuilder`:** writes a layout into a `TileMap` and places prefabs, over several frames.
- **Rooms by hand:** a map or glTF room (F3-035, F3-059) may stand for a room of its size, at its door sockets.

## Non-goals
Caves with free shapes, outdoor worlds (Phase 5b's ground), replacing the sector generator or its saves.

## API sketch
```java
package dev.ember3d.kit.procgen;
DungeonRules rules = DungeonRules.parse(assets.get("dungeon.crypt", JsonValue.class), "dungeon.crypt");
DungeonLayout layout = new DungeonGenerator(rules, roomModules).generate(seed);
DungeonBuild build = new DungeonBuilder(assets, prefabs).begin(world, layout, placement);
while (!build.step(System.nanoTime() + 2_000_000L)) { }        // over frames behind a loading screen
int start = build.room("start");                               // layout.room(i) gives cells, role, doors
```

## API review
- **Happy path:** parse, generate, build. **Names:** room, corridor, door, as in the sector generator.
- **Per-frame calls:** `step` until done. **Cost:** `generate` may take milliseconds, said in its Javadoc.
- **Misuse:** rules that cannot be met (20 rooms of 10 × 10 in 30 × 30 cells) fail with the rule's name and the best
  try.

## Data
A save keeps the seed, `DungeonGenerator.VERSION`, and what changed in rooms, as for sectors (F3-040). A changed layout
raises the version; golden tests say when.

## Performance
40 rooms on 2 storeys: generated within 20 ms on desktop and 100 ms on the phone; built within 2 s on the phone.

## Acceptance criteria
1. 1 000 seeds for each of three rule files: all rooms reachable, all locks solvable, all roles present.
2. Layouts equal the golden ones on desktop and phone.
3. A generated dungeon is played from start to boss: walls stop, doors lock, guards find ways on its navmesh.
4. A room made by hand appears with its doors joined.

## Tests
`DungeonGeneratorTest` (1 000 seeds), `DungeonGoldenTest`, `DungeonCheckTest` (broken layouts), `DungeonRulesTest`,
`DungeonBuilderTest`.

## Risks and open questions
1. A navmesh for a dungeon made while playing is built then, not baked: about the tiles' time of F3-101. *Proposed:*
   behind the loading screen.
2. The minimap widget reads sectors today. *Proposed:* it reads dungeons too only when a game needs it.

## Implementation notes (I3-1190, 2026-12-23)
- **Kit:** `DungeonRules`, `DungeonGenerator` (with `DungeonDigger` for corridors and `DungeonWays` for distances),
  `DungeonLayout`, `DungeonCheck`, `DungeonBuilder`, `DungeonBuild`. A layout keeps every cell, so rooms may have any
  shape later (F3-112).
- **Core:** `TileMap.pieceDepth`. **Nav:** `NavLevelInput.add(TileMap, NavInput)`.
- **Demo:** `demo-tiles` has a crypt with guards, a key, a gate and a vault made by hand.
- **Guide:** `guide/editor/dungeons.md`.

**Deviations**
- Stairs are placed before rooms, not after corridors: they need the same free cells on two storeys.
- A room made by hand brings its own walls. The dungeon closes sockets that no corridor meets.
- Opening doors and taking keys is left to the game; the demo shows it. `Rooms` does it for sectors only.
- `border` must be at least `corridor`; with it a corridor always finds a way.

**Measured**

| | Desktop | Phone (RMX3461) | Limit |
|---|---|---|---|
| A dungeon of 40 rooms, 2 storeys | 2.2 ms | 42.5 ms | 20, 100 ms |
| The demo's crypt, 11 to 13 rooms | | 5.6 ms (17.2 ms when the code is cold) | |
| The crypt built, at 8 ms a frame | | 1.28 s | 2 s |
| Its navmesh | | 2.67 s | |

**Checked**
1. `DungeonGeneratorTest`: 1 000 seeds for each of three rule files.
2. `DungeonGoldenTest`; the first 20 crypts give `c03ca61c9615e0ec` on desktop (`DungeonTest`) and on the phone.
3. `DungeonTest`: four dungeons walked from start to key to boss; the gate holds without the key; guards walk from room
   to room and never through the gate.
4. `DungeonTest`: the vault's socket is at its doorway, in a dungeon that is moved and turned.

`DungeonBuilderTest` is part of `DungeonTest` in the demo, where a tile set and prefabs are.
