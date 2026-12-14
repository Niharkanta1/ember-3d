# F3-039 — Sector streaming

- Status: Implemented (2026-12-14); approved by the developer 2026-12-14
- Phase: 3
- Module / package: `kit-gameplay` (`dev.ember3d.kit.procgen`); one optional key added to F3-038's rules; no
  `ember-core` change
- Depends on: F3-021 (level loading), F3-035 (room modules, `RoomGrid`), F3-036 (view culling), F3-038 (generator),
  spike S3-08 (a 20-room sector loads in 57 ms on the phone, so 2–3 ms a room)
- Task: I3-430

## Goal
Keep the world around the player loaded without hitches: sectors are generated as the player approaches, their rooms
are loaded nearest first, a few a frame within a per-frame time budget, and rooms far behind are unloaded, so a world
of any size plays without long loads or dropped frames.

## Scope
- **`WorldStreamer`** (plain class, not an `EntitySystem`): the scene calls `update(x, z)` once a frame (UPDATE
  phase) with the player's position. It owns which sectors are generated and which rooms are loaded.
- **The unit of loading is the room** (open question 1). A room is wanted when the nearest point of its footprint is
  within `loadDistance` of the player, and unloaded when it is beyond `unloadDistance` (larger, so a player standing on
  the line does not load and unload a room every frame).
- **Sectors are generated on demand:** when a sector's square comes within `loadDistance` of the player, its layout is
  generated (F3-038, 0.02–0.9 ms) and kept. Layouts of sectors more than `keepSectors` sectors away (Chebyshev
  distance from the player's sector, default 2) are dropped; generating again gives the same layout, and room changes
  live in the save (F3-040), not in the layout.
- **Each frame,** in this order, until the frame's budget (`budgetMillis`, default 4) is used:
  1. unload rooms beyond `unloadDistance` (cheap; all of them, not budgeted);
  2. generate at most one missing sector, nearest first;
  3. load wanted rooms nearest first (ties: sector, then room index, so the order is deterministic), at least one room
     a frame when any is waiting, so one slow room cannot stall streaming.
  The clock is `System.nanoTime` (tests pass their own).
- **`prime(x, z)`** loads every wanted room at once, without a budget: for the start of a world or after a teleport,
  behind a loading screen. It also takes the first-use shader cost (S3-08: the first sector paid for shader warm-up).
- **Placement:** a room's entities come from `LevelLoader.load(world, module.asset(), placement)` with
  `RoomGrid.placement(layout.worldCellX(room), layout.worldCellZ(room), room.turns(), cellSize, m)`.
- **Pieces at sockets.** A socket's opening gets one piece, by kind: `door` (a connection), `locked` (a connection with
  a lock), `cap` (an unused socket), `exit` (the door between two sectors). Their prefab IDs come from an optional
  `pieces` object in the rules (`{"door": "prefab.door", "locked": "prefab.door.locked", "cap": "prefab.wall",
  "exit": "prefab.door"}`); a kind left out places nothing. A piece spawns with `PrefabLibrary.spawn` at the socket's
  world pose (`RoomGrid.socketPose`: the middle of the cell edge, y 0) turned to face the socket's world side.
  - **One piece per opening, shared by the rooms on both sides:** a door between rooms A and B, or an exit between two
    sectors, is spawned when the first of its rooms loads and destroyed when the last unloads, so neither room ever
    shows a hole into an unloaded room. A cap belongs to its one room.
  - Two exits that face each other (one in each sector) are one opening, keyed by its world cell edge.
- **Events** on the world's `EventBus`, published synchronously so handlers see the entities:
  - `SectorGenerated(layout)`: a layout was generated (minimap F3-042 records it as known).
  - `RoomLoaded(layout, room, entities)`: after a room and its pieces are built; persistence (F3-040) applies the
    room's saved changes here, games spawn enemies at its spawn points.
  - `RoomUnloading(layout, room, entities)`: before a room's entities are destroyed; persistence reads their state.
  `entities` is the room's own entities (not shared pieces), valid during the handler only.
- **`RoomBuilder`** (interface): the work of building and destroying a room, so the streaming logic is tested
  headless without glTF files. `LevelRoomBuilder` is the real one (`LevelLoader` + `PrefabLibrary`).
- **Statistics:** loaded rooms, loaded sectors, kept layouts, waiting rooms, the last frame's streaming time and the
  worst since `resetStats()`, for the debug overlay and the device runs.
- **Assets:** the room modules and piece prefabs are loaded by the game before streaming starts (one asset group for
  the world) and stay loaded (open question 3). Streaming never loads files.

## Non-goals
- Loading on another thread (GL resources and the world are single-threaded; the assets are already in memory).
- Splitting a room's loading across frames (open question 1); level of detail for far rooms.
- Applying saved room changes (F3-040), doors that open and keys picked up (F3-041), the minimap (F3-042), enemies
  and loot (Phase 4). This task publishes the events they use.
- Pieces chosen by socket tag or width (one prefab per kind now).

## User-facing behaviour
```java
ProcgenRules rules = ProcgenRules.parse(assets.json("procgen.world"), "procgen.world");
RoomModules modules = new RoomModules(assets, 12f);
WorldStreamer streamer = new WorldStreamer(world(), events, new SectorGenerator(rules, modules), seed,
        new LevelRoomBuilder(levelLoader, prefabs, rules, modules.cellSize()), StreamSettings.defaults(12f));
streamer.prime(player.x, player.z);                       // behind the loading screen
events.on(RoomLoaded.class, e -> spawnEnemies(e));       // games and F3-040 react to rooms

// every frame, UPDATE phase:
streamer.update(playerTransform.position.x, playerTransform.position.z);
```

## API sketch
```java
package dev.ember3d.kit.procgen;

@PublicApi public final class WorldStreamer {
    public WorldStreamer(World world, EventBus events, SectorGenerator generator, long worldSeed, RoomBuilder builder,
            StreamSettings settings);
    public void update(float x, float z);                 // budgeted; call once a frame
    public void prime(float x, float z);                  // loads every wanted room now
    public void unloadAll();                              // RoomUnloading for each room, then destroys everything
    public long worldSeed();
    public SectorLayout layout(int sx, int sz);           // a kept layout, or null
    public boolean isLoaded(int sx, int sz, int room);
    public int sectorX(float x); public int sectorZ(float z);
    public Stats stats(); public void resetStats();
    public record Stats(int loadedRooms, int waitingRooms, int keptLayouts, int pieces, float lastMillis,
            float worstMillis) {}
}

@PublicApi public record StreamSettings(float cellSize, float loadDistance, float unloadDistance, int keepSectors,
        float budgetMillis) {
    /** loadDistance 4 cells, unloadDistance 6 cells, keepSectors 2, budgetMillis 4. */
    public static StreamSettings defaults(float cellSize);
    // constructor checks: cellSize > 0, 0 < loadDistance < unloadDistance, keepSectors >= 1, budgetMillis > 0
}

@PublicApi public interface RoomBuilder {
    /** Builds a room's entities at the placement; adds them to out. */
    void buildRoom(World world, SectorLayout layout, SectorLayout.Room room, Matrix4 placement, IntArray out);
    /** Spawns the piece of that kind at (x, 0, z), facing yawDegrees about +Y; World.NONE when the kind has none. */
    int buildPiece(World world, Piece kind, float x, float z, float yawDegrees);
    enum Piece { DOOR, LOCKED, CAP, EXIT }
}

@PublicApi public final class LevelRoomBuilder implements RoomBuilder {
    public LevelRoomBuilder(LevelLoader loader, PrefabLibrary prefabs, ProcgenRules rules, float cellSize);
}

@PublicApi public record SectorGenerated(SectorLayout layout) {}
@PublicApi public record RoomLoaded(SectorLayout layout, int room, IntArray entities) {}
@PublicApi public record RoomUnloading(SectorLayout layout, int room, IntArray entities) {}

// ProcgenRules (F3-038), added: the optional "pieces" object
public String piece(RoomBuilder.Piece kind);              // prefab ID, or null
```
Entities are destroyed by the streamer (`World.destroy` on those still alive and still the ones it made), not by the
builder, so a fake builder in tests only creates entities.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Names:** sector, room, socket, piece, door, cap, exit, load, unload, prime: the words of ADR3-006 and F3-035.
- **One owner:** the streamer owns loaded rooms and pieces; games react through events instead of reaching in.
- **Testable seam:** `RoomBuilder` is the only place that touches assets; everything else is logic over layouts.
- **No per-frame allocation** in `update` when nothing loads or unloads (scratch lists reused); loading allocates, as
  `LevelLoader` does.

## Data model
- Rules JSON gains `"pieces": {"door": id, "locked": id, "cap": id, "exit": id}`, all optional; unknown kinds and
  non-text values are rules problems. The generator's layouts and `VERSION` are unchanged (pieces are not in the hash).
- In memory: kept layouts by sector; loaded rooms by (sector, room) with their entity lists; openings by world cell
  edge with their piece entity and a count of loaded rooms using it.

## Dependencies
- `ember-core`: `ember.ecs` (`World`), `ember.event` (`EventBus`), `ember.scene3d` (`LevelLoader`, `RoomGrid`),
  `ember.data` (`PrefabLibrary`); libGDX `Matrix4`, `IntArray`. Within the kit: `kit.procgen` only.

## Lifecycle/resource ownership
- The scene creates the streamer when the world starts and calls `unloadAll()` when it ends (or the world is cleared
  with the scene). The streamer disposes nothing: assets belong to the game's asset group.
- Event handlers must not destroy a room's entities themselves; they may add entities (enemies), which the game owns.

## Error handling
- Bad settings: `IllegalArgumentException` naming the value.
- A sector that cannot be generated (`ProcgenException`, F3-038) or a room that cannot be built (`LevelException`
  from a strict loader): thrown from `update`/`prime` with the sector and room in the message; in dev runs this is
  a content bug to fix, not something to hide. Entities made by the failed room are destroyed first.
- A piece kind whose prefab ID is unknown: `LevelRoomBuilder`'s constructor checks every named prefab and reports all
  missing ones at once.

## Performance considerations
- Budget: 4 ms a frame on the phone (S3-08: a room costs 2–3 ms there), so about one room a frame; a sector of 20
  rooms streams in about 20 frames (a third of a second at 60 fps). With 12 m cells and the default 48 m load
  distance, the player sees rooms appear well beyond the camera's useful view.
- About 40–50 rooms are loaded at a time with the defaults (a circle of 4 cells' radius); view culling (F3-036) keeps
  the render calls of rooms off screen out of the frame.
- `update` with nothing to do: one pass over loaded rooms (distances) and the 3×3 sectors around the player.
- The phone measurement (no frame over budget while walking across sectors) needs a real room set: it is done in
  `demo-world` (I3-470), which shows `stats()` (open question 2).

## Worked example
Cells 12 m, grid 8 (sectors 96 m), defaults. The player starts at the middle of sector (0, 0), at (48, 48).
`prime(48, 48)` generates (0, 0) only (its neighbours start exactly 48 m away, and "within" means closer than the
distance) and loads its rooms within 48 m of the player, with their doors and caps. The player walks +X; sector
(1, 0) starts at x = 96, so as soon as x passes 48 it is generated, and its rooms whose footprints come within 48 m
load nearest first, about one a frame. The exit between the sectors at world cells (7, k) and (8, k) is one
opening: its piece spawns with whichever of the two rooms loads first. Rooms of (0, 0) more than 72 m behind the
player unload (`RoomUnloading` first). When the player is in sector (3, 0), sector (0, 0)'s layout (3 sectors away) is
dropped; walking back generates it again, with the same hash.

## Acceptance criteria
1. Moving the player loads exactly the rooms within `loadDistance` (after enough frames) and unloads those beyond
   `unloadDistance`; rooms in between keep their state.
2. Each frame's streaming work stops when its budget is used, with at least one room loaded when any is waiting
   (checked with a test clock).
3. Every opening between two loaded rooms, or a loaded room and an unloaded one, has exactly one piece of the right
   kind at the right pose; no piece is left when both rooms are unloaded; caps come and go with their room.
4. `SectorGenerated`, `RoomLoaded` and `RoomUnloading` arrive once per event, in order, with the room's entities alive.
5. Layouts beyond `keepSectors` are dropped and regenerate with the same hash.
6. Walking 10 sectors and back leaves no entity behind except the loaded rooms' (entity count returns to its level).

## Tests
- `WorldStreamerTest` (kit-gameplay, the F3-038 test modules and rules, a fake `RoomBuilder` that creates one entity
  per room and one per piece, a test clock): criteria 1–6; deterministic load order; `prime`; `unloadAll`; settings
  checks.
- `LevelRoomBuilderTest`: missing piece prefabs reported together (the room loading itself needs glTF, so it is
  checked in `demo-world`).
- `ProcgenRulesTest`: the `pieces` object (valid, unknown kind, bad value).
- Commands: `gradlew -q :kits:kit-gameplay:test`, then `gradlew check --continue`.

## Risks/open questions
1. **Whole rooms as the unit** (the outline's question 1): proposed yes. S3-08's rooms cost 2–3 ms on the phone,
   within the 4 ms budget; a module set with heavier rooms would need parts-of-rooms loading, left for later.
2. **Distances and memory** (question 2): proposed load 4 cells, unload 6 cells, keep layouts of sectors up to 2 away
   (25 layouts at most, a few KB each). The phone measurement goes to `demo-world` (I3-470), since this task has no
   real room set; is that acceptable, or should I3-430 add a small streaming scene to an existing demo now?
3. **Assets stay loaded all game** (question 3): proposed yes; a room set is tens of files and a few MB. Loading asset
   groups per sector is left for later.
4. **Shared openings** keep a piece alive while either room is loaded; a door's open/closed state (F3-041) then lives
   with the opening, not a room. F3-041 builds on this.
5. **Teleports** (a death returning the player to a safe room, GD3-001) call `prime` at the new place; the rooms near
   the old place unload over the following frames.

## Implementation notes (2026-12-14, I3-430)
- **Delivered:** in `kit.procgen`: `WorldStreamer`, `StreamSettings`, `RoomBuilder` (with `Piece`),
  `LevelRoomBuilder`, the events `SectorGenerated`, `RoomLoaded`, `RoomUnloading`; the optional `pieces` object in
  `ProcgenRules` (`piece(kind)`); `SectorGenerator.rules()`. Tests: `WorldStreamerTest` (12), `LevelRoomBuilderTest`
  (2), one more `ProcgenRulesTest`.
- **Checks run:** `gradlew -q :kits:kit-gameplay:test`: 102 tests, all pass. `gradlew -q check --continue`: exit 0,
  1,000 tests, no failures.
- **Deviations from the spec:**
  - `LevelRoomBuilder(loader, prefabs, rules)` has no cell size (the streamer computes every pose).
  - Two accessors added: `SectorGenerator.rules()` (the streamer reads the grid from it) and
    `WorldStreamer.settings()`.
  - A layout is dropped only when it is beyond `keepSectors` **and** none of its rooms is loaded.
  - The worked example's sector edges were off by half a cell: cell centres sit at multiples of the cell size, so
    sector 0 spans −6 m to 90 m with 12 m cells (`sectorX(x)` = ⌊(x + cell/2) / (grid × cell)⌋), not 0 to 96 m.
  - `prime` is not counted in `stats()`' frame times. `Stats.pieces` counts openings and caps, including kinds the
    rules give no prefab.
  - Sector generation in `update` is not budget-checked: at most one a frame, before rooms load (0.04–0.9 ms).
- **Not verified:** `LevelRoomBuilder` building real rooms and pieces (needs glTF; `demo-world`, I3-470); the phone
  measurement (no frame over budget while walking), also in `demo-world`, as approved with the spec.
