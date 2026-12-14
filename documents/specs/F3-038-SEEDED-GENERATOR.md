# F3-038 — Seeded generator

- Status: Implemented (2026-12-14); approved by the developer 2026-12-14
- Phase: 3
- Module / package: `kit-gameplay` (`dev.ember3d.kit.procgen`, new); one factory added to `ember.scene3d.RoomModule`
- Depends on: ADR3-006 (generated worlds, determinism, versioning), ADR3-007 (`kit.procgen`), GD3-001 (decision 1:
  safe rooms), F3-035 (room modules, `RoomGrid`), spike S3-08 (the prototype generator and its budgets)
- Task: I3-420

## Goal
Generate one sector of the world from a seed: room modules placed on the sector's grid and joined at their sockets
into a room graph, with a safe room, a boss room behind a locked door and its key, and a door on each sector edge that
lines up with the neighbouring sector's. The same world seed, sector and generator version always give the same
sector, on every device, whatever order sectors are generated in.

## Scope
- **The world is a grid of sectors** `(sx, sz)`, each `grid × grid` cells (rules, default 8). Sector cell `(i, j)` is
  world cell `(sx × grid + i, sz × grid + j)`, so `RoomGrid.placement` places a room in the world directly (F3-039).
- **Edge doors join sectors.** Every edge between two neighbouring sectors has exactly one door, at a cell along the
  edge chosen from the edge's own seed (the world seed and the two sectors' coordinates, ordered so both sides compute
  the same value). The cell is never a corner (index 1 to grid − 2). A sector therefore has four exits, and its
  neighbour's matching exit is on the next world cell across the edge, facing back.
- **Generation of a sector** (deterministic; every draw from one `RandomXS128`):
  1. **Seed:** `sectorSeed(worldSeed, sx, sz, VERSION)` (S3-08's SplitMix64 steps); attempt `a` (below) mixes `a` in.
  2. **Safe room** (role from the rules, default `"safe"`) at the grid's middle, turned at random. It is where the
     player returns after a death (GD3-001); sector (0, 0)'s safe room is where a new world starts.
  3. **Paths to the four edge doors,** in a fixed order (+Z, +X, −Z, −X): grown from the open socket nearest to the
     door cell (ties broken by the random), placing modules of the fill role (default `"normal"`) until a room has a
     socket on the door cell facing out of the sector. That socket becomes the exit.
  4. **Fill** to the room count (a random number in the rules' range) from random open sockets, as S3-08.
  5. **Special rooms** in the rules' order, each at an open socket chosen by its placement: `deepest` (the boss: the
     open socket of the deepest room that fits it), `random`, or `leaf` (a socket of a room with only one connection).
     A special room may be **locked**: its one door gets the lock's key tag, and the key goes into another room of the
     same sector that is reachable without that door (any room except the safe room and the locked one, picked at
     random among the deeper half).
  6. **Joins and caps:** an open socket that faces a socket of a neighbouring room with the same tag is joined (loops
     are allowed); every other open socket is capped.
  7. **Depth** of each room is its door count from the safe room (breadth-first over connections, locked ones
     included), computed at the end.
- **Joining rule:** two sockets join only when their tags are equal (`"door"` with `"door"`); edge doors use the rules'
  edge tag (default `"door"`). A module is placed only where its whole footprint is inside the sector and free.
- **Attempts:** if a path cannot reach its edge door, or a required special room finds no place, the sector is
  generated again with the next attempt number, up to 16 attempts; then `ProcgenException` names the world seed, the
  sector and what could not be placed. The test rules never need more than a few (checked over 1,000 seeds).
- **Rules** are a JSON asset (manifest type `json`, ID such as `procgen.world`), read by `ProcgenRules.parse`:

  ```json
  { "version": 1,
    "grid": 8,
    "rooms": [16, 22],
    "modules": ["room.safe", "room.cross", "room.hall", "room.corner", "room.boss", "room.treasure"],
    "safe": "safe",
    "fill": "normal",
    "edgeTag": "door",
    "specials": [
      { "role": "boss", "place": "deepest", "lock": "key.boss" },
      { "role": "treasure", "place": "leaf" }
    ] }
  ```

  Modules come from `RoomModules` (their roles, weights and sockets are in their glTF files, F3-035); a module's
  weight sets how often it is picked among modules of its role (weights × 1000, rounded, so picks use integers).
- **Output `SectorLayout`**, plain data, no entities: the sector, seed, version and attempt; rooms (`index`, module,
  sector cell, quarter turns, role, depth); connections (two room sockets, lock key tag or null); exits (room socket,
  side, edge cell, neighbour sector); caps (room socket); keys (room, key tag); `safeRoom()`; `roomKey(index)` =
  `"s<sx>_<sz>r<index>"` (the save key F3-040 uses); and a 64-bit FNV-1a `hash()` over everything above (module
  asset IDs by their characters).
- **`RoomModule.of(...)`** (new public factory in `ember.scene3d`): builds a module in code, so the generator's tests
  and tools can use modules without glTF files; `RoomModules` keeps building them from files.
- **Golden tests:** fixed seeds and their layout hashes for `VERSION` 1 in the test sources; a different hash fails
  the build with "the layout changed: bump SectorGenerator.VERSION and update the golden hashes" (ADR3-006).

## Non-goals
- Loading rooms and placing door, cap and exit pieces (F3-039); room state (F3-040); doors that open, keys picked up,
  room fights (F3-041); the minimap (F3-042); enemy and loot placement (Phase 4, from the rooms' spawn points).
- Sector edges without a door, or several doors on one edge (open question 1).
- Keeping old generator versions side by side (F3-040 decides how old saves are handled).
- Tiled maps as hand-made sector plans (ADR3-006 alternative 2): not now.

## User-facing behaviour
```java
ProcgenRules rules = ProcgenRules.parse(assets.json("procgen.world"), "procgen.world");
SectorGenerator generator = new SectorGenerator(rules, new RoomModules(assets, 12f));
SectorLayout sector = generator.generate(worldSeed, 0, 0);
SectorLayout.Room safe = sector.room(sector.safeRoom());
for (int i = 0; i < sector.roomCount(); i++) {
    SectorLayout.Room room = sector.room(i);
    Matrix4 at = RoomGrid.placement(sector.worldCellX(room), sector.worldCellZ(room), room.turns(), 12f, m);
    levelLoader.load(world, room.module().asset(), at);              // F3-039 does this, a few rooms a frame
}
```

## API sketch
```java
package dev.ember3d.kit.procgen;

@PublicApi public final class ProcgenRules {
    public static ProcgenRules parse(JsonValue json, String source);       // ProcgenException on bad rules
    public int grid(); public int minRooms(); public int maxRooms();
    public List<String> modules(); public String safeRole(); public String fillRole(); public String edgeTag();
    public List<Special> specials();
    public record Special(String role, Placement place, String lock) {}   // lock: key tag, or null
    public enum Placement { DEEPEST, RANDOM, LEAF }
}

@PublicApi public final class SectorGenerator {
    public static final int VERSION = 1;
    public static final int MAX_ATTEMPTS = 16;
    public SectorGenerator(ProcgenRules rules, RoomModules modules);       // reads every listed module once
    public SectorGenerator(ProcgenRules rules, List<RoomModule> modules);  // modules made in code (tests, tools)
    public SectorLayout generate(long worldSeed, int sx, int sz);          // ProcgenException after MAX_ATTEMPTS
    public static long sectorSeed(long worldSeed, int sx, int sz, int version);
    /** The cell index (1 .. grid - 2) along the edge on {@code side} of sector (sx, sz) where its edge door is. */
    public static int edgeDoorCell(long worldSeed, int sx, int sz, int side, int grid);
}

@PublicApi public final class SectorLayout {
    public long worldSeed(); public int sectorX(); public int sectorZ(); public int version(); public int attempt();
    public int grid();
    public int roomCount(); public Room room(int index); public int safeRoom();
    public int worldCellX(Room room); public int worldCellZ(Room room);
    public List<Connection> connections(); public List<Exit> exits(); public List<Cap> caps(); public List<Key> keys();
    public String roomKey(int index);                                      // "s0_0r3", "s-1_2r0"
    public long hash();
    public record Room(int index, RoomModule module, int cellX, int cellZ, int turns, String role, int depth) {}
    public record Connection(int roomA, int socketA, int roomB, int socketB, String lock) {}
    public record Exit(int room, int socket, int side, int edgeCell, int neighbourX, int neighbourZ) {}
    public record Cap(int room, int socket) {}
    public record Key(int room, String tag) {}
}

@PublicApi public final class ProcgenException extends RuntimeException { }

// ember.scene3d (F3-035), added:
public static RoomModule of(String asset, String role, int width, int depth, float weight, List<String> tags,
        List<RoomSocket> sockets);                                         // same checks as RoomModules, throws
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Names:** sector, room, socket, connection, exit, cap, key, safe room: the words of ADR3-006, F3-035 and GD3-001.
- **Plain data out:** `SectorLayout` holds no entities and no assets beyond `RoomModule` references, so streaming,
  saves and the minimap read it without loading anything.
- **One way in:** rules from JSON or built by `parse` from a `JsonValue`; modules from `RoomModules` or code.
- **Immutable results:** layouts and rules are read-only after creation (unmodifiable lists).

## Data model
- Rules JSON as above; `version` is the rules format's version (1), separate from `SectorGenerator.VERSION`.
- `SectorLayout` in memory only; saves store the world seed and `VERSION` (F3-040), never the layout.
- Room indices are placement order within a sector; they are stable for one seed and version, which is what makes
  `roomKey` a save key.

## Dependencies
- `ember-core`: `ember.scene3d` (`RoomModule`, `RoomModules`, `RoomSocket`, `RoomGrid`), libGDX `RandomXS128`,
  `JsonValue`. `kit.procgen` depends on nothing else in the kit (ARCHITECTURE lists `kit.common` as allowed).

## Lifecycle/resource ownership
- `SectorGenerator` holds its rules and modules (read once in the constructor); one generator serves a whole world.
  It keeps scratch arrays between calls and is not thread-safe (generation runs on the game thread).
- Layouts own nothing that needs disposing.

## Error handling
- Bad rules (missing fields, a role with no module, a module not loaded, grid below 3 or above 32, a room range
  smaller than the four paths need): `ProcgenException` from `parse` or the constructor, listing every problem.
- A sector that cannot be generated in `MAX_ATTEMPTS`: `ProcgenException` with the seed, the sector and the step.

## Performance considerations
- Budget (S3-08): a 20-room sector under 2 ms on the phone (the prototype measured 0.2–0.9 ms). The paths add a
  nearest-socket search over open sockets (tens), negligible.
- Generation allocates its layout (rooms, lists); it runs when a sector is approached, not every frame.

## Worked example
Rules as above, test modules (safe 1×1 with four doors, cross, corridor, corner, tee, hall 2×1, boss 2×2 with one
door, treasure 1×1 with one door). `generate(42, 0, 0)`: the safe room at cell (4, 4); the +Z edge door at cell
`edgeDoorCell(42, 0, 0, 0, 8)` = say 5, so a path grows until a room covers cell (5, 7) with a socket facing +Z;
likewise +X, −Z, −X; fill to the drawn count of 19; the boss at the deepest open socket, its door locked with
`key.boss`, the key in room 11; the treasure at a leaf; the rest joined or capped. Sector (1, 0)'s −X edge is the
same edge as sector (0, 0)'s +X edge, so `generate(42, 1, 0)` puts its −X exit at cell (0, k) with the same k as
(0, 0)'s +X exit at cell (7, k): world cells 8 + 0 and 7, side by side, facing each other. Generating (1, 0) before
(0, 0) gives the same two layouts.

## Acceptance criteria
1. The same world seed, sector and `VERSION` give the same `hash()`, in any generation order; golden hashes hold.
2. Every sector has one safe room at its middle, every room is reachable from it, no footprints overlap, every
   socket is exactly one of joined, capped or exit, and joined sockets face each other with equal tags.
3. Every sector has four exits; the exit on each edge matches the neighbour's exit cell, side and tag.
4. Each locked special room has one door, locked with its key tag, and the key is in another room of the sector
   reachable from the safe room without passing that door.
5. Rules are checked with every problem reported; impossible sectors fail with a clear `ProcgenException`.
6. 1,000 seeds × 4 sectors with the test rules generate without an exception; a 20-room sector generates in under
   2 ms on desktop (the phone measurement is part of I3-430's or I3-470's device runs).

## Tests
- `SectorGeneratorTest` (kit-gameplay, modules built with `RoomModule.of`): determinism (same seed twice, different
  orders); the invariants of criterion 2 over 1,000 seeds; edge doors matching between neighbours; locks and keys;
  attempts and the exception for impossible rules; the timing check.
- `GoldenLayoutTest`: fixed seeds and sectors → expected hashes for `VERSION` 1.
- `ProcgenRulesTest`: parsing, defaults, every rules problem.
- `RoomModuleTest` or `RoomModulesTest` (ember-core): `RoomModule.of` and its checks.
- Commands: `gradlew -q :kits:kit-gameplay:test :ember-core:test`, then `gradlew check --continue`.

## Risks/open questions
1. **Every edge has exactly one door.** Simple and always connected; a world with walls between some sectors (a
   maze of sectors) needs a connectivity rule and is left for later. Proposed: keep one door per edge for Phase 3.
2. **A safe room in every sector** (the middle room) answers GD3-001's "return to a safe room" without long walks;
   the alternative, a safe room only in sector (0, 0), makes deaths far from home expensive. Proposed: every sector.
3. **Keys in the same sector, before the lock** (the outline's question 2): proposed yes; keys across sectors would
   need F3-040 to track them and are left for later.
4. **Path growth can fail** on small grids or with few module shapes; attempts hide it, and the 1,000-seed test
   shows it stays rare with the test modules. A game's own module set needs the same check (`demo-world`, I3-470).
5. **Device determinism** of the final generator is not re-measured here (S3-08 measured the prototype on the phone
   and emulator); it is integer-only, like the prototype, and the golden hashes are checked on desktop. `demo-world`
   shows a digest on the devices.

## Implementation notes (2026-12-14, I3-420)
- **Delivered:** `kits/kit-gameplay/src/main/java/dev/ember3d/kit/procgen/` (`ProcgenRules`, `SectorGenerator`,
  `SectorLayout`, `ProcgenException`, `package-info`); `RoomModule.of` in `ember.scene3d`; tests `SectorGeneratorTest`,
  `GoldenLayoutTest`, `ProcgenRulesTest` and the code-made module set `TestModules` (kit-gameplay), `RoomModuleTest`
  (ember-core).
- **Checks run:** `gradlew -q :kits:kit-gameplay:test :ember-core:test`: 846 tests, all pass. `gradlew -q check
  --continue`: exit 0, 985 tests, no failures (the two allocation tests that failed in I3-410's run passed this time).
  Over 1,000 seeds × 4 sectors: 3,941 sectors done in the first attempt, 58 in the second, 1 in the third, none later;
  16 to 22 rooms. Generation: 0.044 ms per sector on average on desktop (budget 2 ms).
- **Deviations from the spec:**
  - **Path growth is greedy.** Step 3 as written (a random fill module at the nearest open socket) drifted: only 41%
    of sectors were done in the first attempt and some needed all 16. Each path step now also tries every fill module,
    turn and socket at that socket and keeps the one whose new open socket is nearest the door cell (ties to the
    first in weighted random order). The rest of step 3 is as specified.
  - **A locked special's module must have exactly one socket;** the generator's constructor reports one that does not
    (the spec said "its one door" without a check).
  - **The room count drawn from the range includes the special rooms:** fill stops at count − specials. Paths are
    placed before the count is drawn, so a large grid with few rooms allowed could exceed the maximum; with the test
    rules the count stays in range (16 to 22 seen).
  - **Leaf placement** counts a room's joined doors at the time the special is placed.
- **Not verified:** device determinism of this generator (integer-only like S3-08's prototype; `demo-world`, I3-470,
  shows a digest on the devices); a real glTF module set through `SectorGenerator(rules, RoomModules)` (the
  constructor is covered only by compile; I3-430 loads real modules).
