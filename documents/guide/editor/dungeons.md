# Dungeons

A dungeon is thrown from a **seed** and a file of **rules**: rooms, corridors, stairs, doors with locks, keys, and what
stands in the rooms. The same seed gives the same dungeon on every computer and phone. It is built of a tile set
([Tile maps](tiles.md)).

## Seeing one
`demo-tiles` has the button **Dungeon**. Find the key, then the gate of the boss's room; **L** throws the next one.

## The rules
`dungeons/<name>.dungeon.json`, listed in the manifest as `json` with an ID such as `dungeon.crypt`. All sizes are in
cells of the tile set.

```json
{ "version": 1, "size": [36, 36], "storeys": 2, "rooms": [11, 13], "roomSize": [4, 6],
  "corridor": 2, "border": 2, "loops": 0.2, "stairs": { "count": [1, 2], "length": 2 },
  "roles": [
    { "role": "start", "place": "start", "storey": 0 },
    { "role": "boss", "place": "far", "size": [6, 8], "lock": "key.boss" },
    { "role": "vault", "place": "aside" } ],
  "modules": ["map.vault"],
  "contents": { "normal": [ { "prefab": "prefab.guard", "count": [0, 1] },
                            { "prefab": "prefab.barrel", "count": [1, 3], "at": "wall" } ] },
  "tiles": { "set": "tileset.stone" },
  "prefabs": { "locked": "prefab.gate", "key": "prefab.key" } }
```

Where a number may be a range, write `3` or `[least, most]`.

| Key | Meaning | If left out |
|---|---|---|
| `size` | cells along X and Z, 8 to 256 | needed |
| `storeys` | 1 to 8 | 1 |
| `rooms` | how many, all storeys together | needed |
| `roomSize` | length of a room's sides, from 3 | 4 to 8 |
| `corridor`, `border` | cells across a corridor (1 to 4); free cells round each room, at least as many | 2; the corridor's |
| `loops` | ways more than are needed, as a part of those: 0 is a tree, 1 twice as many | 0.15 |
| `stairs` | `count` from each storey to the next, `length` in cells, as the tile set's piece is | 1, 2 |
| `fill` | the role of rooms that have no other | `normal` |
| `roles` | see below; one must have `"place": "start"` | needed |
| `modules`, `moduleShare` | rooms made by hand; how many of the `fill` rooms are such | none, 0.25 |
| `contents` | what stands in rooms, by role | nothing |
| `tiles` | `set`, the groups `floor`, `corridor`, `wall`, `stairs`, the wall's pieces `door` and `locked`, and `stairsPiece` | groups and pieces of these names |
| `prefabs` | `door` and `locked` for doorways, `key` | open doorways |

**A role:** `role` is its name, `count` how many (1), `size` the length of its sides, `storey` the only storey it may be
on, `lock` the key that opens all its doors. `place` is

- `start`: where the player begins;
- `far`: as far from the start as there is; the way to the first of these is the main way;
- `aside`: off the main way;
- `near`: close to the start;
- `any`.

**Contents:** `prefab` is an ID or a list to choose from; or `loot` names a table that the game rolls. `count` how many,
`every` one more for each so many cells, `chance` 0 to 1 for each, `at` `any`, `wall` (its back to the wall) or
`middle`. Doorways stay free. Rooms made by hand hold what was put into them.

**A room made by hand** is a map or model with a `room` and sockets, as for generated worlds
([Maps and prefabs](../04b-map-and-prefab-editor.md)). Its role is the one it says; give a map as cells the size of the
tile set's. It brings its own floor and walls and leaves its sockets open: the dungeon puts a doorway where a corridor
comes, and a wall where none does. A tile map in it stands half a cell back: `"position": [-1, 0, -1]` for cells of 2 m.

**If the rules cannot be met**, the error says which was in the way after 16 attempts, for example
`"rooms": only 7 of at least 20 found a place in 30 x 30 cells`.

## In a game
```java
DungeonRules rules = DungeonRules.parse(assets.get("dungeon.crypt", JsonValue.class), "dungeon.crypt");
DungeonLayout layout = new DungeonGenerator(rules, new RoomModules(assets, 2f)).generate(seed);
DungeonBuild build = new DungeonBuilder(assets, prefabs).begin(world, layout, null);

// each frame behind a loading screen
if (build.step(System.nanoTime() + 4_000_000L)) {
    NavLevelInput source = new NavLevelInput(assets);
    source.add(build.tiles(), input);                       // and add(level, input) for each of build.levels()
    build.middle(layout.start(), position);                 // the player begins here
}
```

- **Doors and keys:** `build.door(door)` is the prefab in a doorway; its `Door` component says the lock.
  `build.keyEntity(i)` is a key. Opening and taking is the game's: `DungeonPlay` in `demo-tiles` shows it in 40 lines,
  with an obstacle in the gate so that guards do not try to pass.
- **Hiding what is over the player:** `build.entities(storey, list)` gives everything of a storey.
- **Saves:** keep the seed, `DungeonGenerator.VERSION` and what changed, by `layout.roomKey(room)`. Another version
  makes another dungeon of the same seed.
- **Time:** on the test phone the crypt is thrown in 6 to 17 ms and built in 1.3 s; its navmesh takes 2.7 s. 40 rooms
  take 43 ms.
- `layout.plan(0)` is a storey as text, for logs.
