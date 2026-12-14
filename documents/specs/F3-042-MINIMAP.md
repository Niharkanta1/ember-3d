# F3-042 — Minimap and room reveal

- Status: Implemented (2026-12-14)
- Phase: 3
- Module / package: `kit-gameplay` (`dev.ember3d.kit.procgen`); one state bit added to F3-040's `WorldState`, set by
  F3-041's `Rooms`; no `ember-core` change (the skin's `white` drawable is enough)
- Depends on: F3-038 (layouts), F3-040 (room flags), F3-041 (`RoomEntered`, cleared, locks, keys), F-012 (UI, skin,
  `dp`)
- Task: I3-460

## Goal
Show the player where they have been: rooms appear on a map once visited, with the safe room, cleared rooms, the boss
room, treasure, keys and locked doors marked, and doorways leading to unvisited rooms hinted, readable on a phone as a
corner minimap and as a full map the player can pan and zoom.

## Scope
- **Visited, not loaded.** F3-040's "seen" bit is set when a room *loads* (rooms load 48 m around the player), so it
  cannot drive the map. A new state bit, **visited** (4), is set by `Rooms` on `RoomEntered` (F3-041); the room flag
  format is unchanged apart from the extra bit (`"5"` = seen and visited). `WorldState.isVisited` / `setVisited`.
- **Map data from layouts, not geometry** (`WorldMap`): rooms as footprints on the world grid, doors at their sockets.
  - It knows which sectors have visited rooms from the flags (one scan of `WorldFlags.keys()` when created, then
    `RoomEntered` events), and gets their layouts from the streamer when kept, otherwise from the generator (0.05 ms
    each), cached while the map lives. So a loaded save shows its map at once, before any room streams in.
  - **Reveal** (open question 1): a room is drawn in full once **visited**. A room next to a visited one through a
    door (any door, open or closed, or an exit) is drawn as an **outline** (open question 2): a hint of where to go.
    Nothing else is drawn.
  - **Marks**, from the layout and the flags: the safe room (rules' safe role), the boss and treasure rooms (any
    special role, by name), a key not yet taken in a visited room, locked doors whose key is not taken, cleared
    rooms (filled), uncleared visited rooms (filled, darker), exits between sectors.
- **`MinimapWidget`** (Scene2D `Widget`, `kit.procgen`): draws a `WorldMap` with the skin's `white` drawable tinted by
  a `MapStyle`, clipped to its bounds.
  - **Corner mode** (default): a square, `MapStyle.cornerSize` (120 dp), centred on the player and turned so world +Z
    is up; `MapStyle.cornerCells` (9) cells across.
  - **Full mode** (`setFull(true)`, the game binds a button or an input action): fills its layout cell (the game puts
    it in a full-screen table), centred on the player when opened, `MapStyle.fullCellDp` (16 dp per cell) by default;
    **drag** pans, **pinch** (touch) or the **mouse wheel** zooms between 6 and 48 dp per cell; touches are not passed
    to the game while it is open.
  - The player is a dot with a short tick in its facing direction.
  - Sizes scale with `ui().dp` (F-012), so the map reads the same on a phone and a monitor.
- **No per-frame allocation:** the widget walks the visible cell window of cached layouts; projections use fields.

## Non-goals
- Fog of war over the 3D world; markers placed by the player; a map of rooms never near a visited one.
- Map textures or icons from art (shapes only; a game can subclass the widget's drawing later).
- Rooms "seen" through open doors (open question 1).

## User-facing behaviour
```java
WorldMap map = new WorldMap(events, streamer, state, flags);        // after WorldState and Rooms
MinimapWidget minimap = new MinimapWidget(map, ui().skin(), MapStyle.defaults(ui()));
ui().root().add(minimap).expand().top().right().pad(ui().dp(8));

// every frame, after rooms.update:
minimap.setPlayer(playerTransform.position.x, playerTransform.position.z, playerYawDegrees);
// a map button or input action:
minimap.setFull(!minimap.isFull());
```

## API sketch
```java
package dev.ember3d.kit.procgen;

@PublicApi public final class WorldMap {
    public enum Shown { HIDDEN, OUTLINE, VISITED }
    public WorldMap(EventBus events, WorldStreamer streamer, WorldState state, WorldFlags flags);
    public void dispose();
    public float cellSize();
    /** Calls the visitor for every shown room whose footprint meets the world cell window, then its doors. */
    public void visit(int minCellX, int minCellZ, int maxCellX, int maxCellZ, Visitor visitor);
    public int visitedRooms();                                   // tests, debug overlay

    public interface Visitor {
        void room(SectorLayout layout, int room, Shown shown, boolean cleared, Mark mark);
        void door(SectorLayout layout, int room, int socket, int worldCellX, int worldCellZ, int side, Door door);
        void key(SectorLayout layout, int room);
    }
    public enum Mark { NONE, SAFE, BOSS, TREASURE, SPECIAL }
    public enum Door { OPEN, CLOSED, LOCKED, EXIT }
}

@PublicApi public record MapStyle(float cornerSize, int cornerCells, float fullCellDp, float minCellDp, float maxCellDp,
        Color background, Color room, Color cleared, Color outline, Color door, Color locked, Color player,
        Color safe, Color boss, Color treasure, Color key) {
    public static MapStyle defaults(Ui ui);                      // sizes in pixels from ui.dp; colours from UiPalette
}

@PublicApi public final class MinimapWidget extends Widget {
    public MinimapWidget(WorldMap map, Skin skin, MapStyle style);
    public void setPlayer(float x, float z, float yawDegrees);
    public void setFull(boolean full); public boolean isFull();
    public void setZoom(float pixelsPerCell); public float zoom();
    public void pan(float dxPixels, float dyPixels);
    /** World (x, z) to widget-local pixels, for tests and markers. */
    public Vector2 toLocal(float x, float z, Vector2 out);
}

// WorldState (F3-040), added:
public boolean isVisited(int sx, int sz, int room);
public void setVisited(SectorLayout layout, int room);           // Rooms calls it on RoomEntered (F3-041)
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Model and view apart:** `WorldMap` (data, headless-testable) and `MinimapWidget` (drawing, input); a game can
  draw its own map from `WorldMap.visit`.
- **Names:** visited, outline, cleared, locked, safe, boss, treasure: GD3-001's words.
- **One source of truth:** the flags; the map holds only caches it can rebuild.

## Data model
- Room flag state bits: 1 seen (loaded once), 2 cleared, **4 visited** (new). Older flags without it read as not
  visited; F3-040's tests and format stay valid.
- Nothing else saved; pan and zoom are not saved.

## Dependencies
- `ember-core`: `ember.ui` (`Ui`, `UiPalette` for defaults), `ember.save` (`WorldFlags`), `ember.event`; libGDX
  Scene2D (`Widget`, `Skin`, `ActorGestureListener`, `ScissorStack` via `clipBegin`).
- `kit.procgen`: `WorldStreamer`, `WorldState`, `SectorLayout`, `SectorGenerator`, F3-041's events.

## Lifecycle/resource ownership
- `WorldMap` lives with the world's scene (`dispose()` cancels its subscription); its layout cache is plain data.
- `MinimapWidget` owns nothing disposable (the skin is the UI's).

## Error handling
- A flag key that does not parse as a room key is skipped (F3-040 already warns about malformed values).
- `setZoom` outside the style's range is clamped.

## Performance considerations
- Corner mode: about 9 × 9 cells, so tens of rooms and doors, one `draw` of `white` each (one batch, one texture).
- Full mode at 6 dp per cell on a 2400-px-wide phone: about 130 × 60 cells, at most a few hundred visited rooms
  drawn; still one texture, no state changes.
- `WorldMap` regenerates a layout once per sector with visited rooms (0.05–0.9 ms) and caches it.

## Worked example
A loaded save has visited rooms 0, 3 and 4 of sector (0, 0) and room 2 of sector (1, 0). `new WorldMap(...)` scans the
flags, finds sectors (0, 0) and (1, 0), and takes their layouts (kept by the streamer or regenerated). The corner map
around the player in room 4 shows rooms 0, 3 and 4 filled (0 with the safe mark), room 4 darker (not cleared), an
outline for room 7 behind room 4's closed door, a red bar on the boss door (key not taken), and the +X exit as a gap
at the sector edge. Entering room 7 publishes `RoomEntered`; `Rooms` sets visited; the map draws room 7 filled on the
next frame and outlines its neighbours.

## Acceptance criteria
1. Rooms are drawn only once visited; their door neighbours appear as outlines; others are hidden.
2. A new `WorldMap` on a loaded save (no rooms loaded yet) knows every visited room, with layouts regenerated.
3. Safe, boss, treasure, keys not taken, locked doors without their key, cleared and uncleared rooms are told apart.
4. The widget's projection puts the player at the centre in both modes, +Z up; zoom is clamped; pan moves the view.
5. `draw` allocates nothing after warm-up (checked with a counting `Batch`).
6. On the phone, the corner map is readable (rooms and marks distinguishable at 120 dp) — checked in `demo-world`
   (I3-470) with a screenshot.

## Tests
- `WorldMapTest` (kit-gameplay; F3-038 test modules; streamer with a fake builder; `Rooms` driving visits): criteria
  1–3, and visits recorded by `Rooms`.
- `MinimapWidgetTest`: projection, zoom clamp, pan, and a counting `Batch` (a small test implementation) for what is
  drawn and criterion 5. The skin is a test skin with a `white` drawable made from a 1×1 `TextureRegion` without GL
  (a region over a null texture is enough for a counting batch).
- `WorldStateTest`: the visited bit.
- Commands: `gradlew -q :kits:kit-gameplay:test`, then `gradlew check --continue`.

## Risks/open questions
1. **Reveal on entering only** (the outline's question 1): proposed; rooms seen through open doors would need view
   tests and change little on a small map.
2. **Outlines for door neighbours** (question 2): proposed yes; they show where unexplored doors lead without giving
   away room shapes far ahead.
3. **The map is drawn north-up** (world +Z up), not turned with the player: proposed; easier to read for a top-down
   twin-stick game whose camera does not turn (F3-027).
4. **Headless drawing tests** rely on a counting `Batch`; how the map looks is checked on the devices in I3-470.

## Implementation notes (2026-12-14, I3-460)
- **Delivered:** in `kit.procgen`: `WorldMap` (with `Shown`, `Mark`, `DoorKind` and `Visitor`), `MapStyle`,
  `MinimapWidget`; `WorldState.isVisited`/`setVisited` (state bit 4); `Rooms` sets visited just before publishing
  `RoomEntered`. Tests: `WorldMapTest` (6), `MinimapWidgetTest` (4), and the test helper `CountingBatch` (a `Batch`
  that counts draws by colour, written out in full so it allocates nothing).
- **Deviations from the API sketch:**
  - The door enum is `WorldMap.DoorKind`, not `Door`, which would clash with F3-041's `Door` component in the same
    package.
  - `MapStyle` sizes are in UI units (a `line` width and the colours `exit` and `special` are added);
    `MapStyle.defaults(float dp)` is there for tests. `setZoom`/`zoom` take UI units per cell.
  - `WorldMap` also has `grid()`, `shown(sx, sz, room)` (tests, debug) and `invalidate()`, for a game that changes
    flags directly (a loaded slot, a debug command).
  - `MinimapWidget` adds its touch listeners when it is put on a stage, since libGDX's gesture detector needs a
    running application. It is touchable only in full mode, so the corner map never takes the game's touches.
- **Behaviour:** the map knows a sector once it has a visited room, and also keeps its four neighbours, so rooms
  across an exit can show as outlines. Its caches are rebuilt only after `RoomEntered`, `RoomCleared`, `DoorOpened`
  or `KeyTaken`; `visit` and `draw` allocate nothing otherwise. An open door is drawn as a gap and a closed one as a
  bar; a locked door (key not taken) is red, and exits are blue.
- **Allocation tests:** the probe showed `Rooms.update` allocating only during JIT warm-up (sporadic and shrinking,
  48–1,032 bytes, none after about 12,000 updates up to 40,000). That made the F3-041 check flaky in full kit runs.
  This check and the new widget check now warm up for 20,000 iterations and read `getCurrentThreadAllocatedBytes()`.
- **Tests run:** `gradlew -q :kits:kit-gameplay:test` three times in a row, 133 tests each, all pass;
  `gradlew -q check --continue`, exit 0, 1,031 tests. An earlier full check failed only `CombatAllocationTest`
  (960 bytes), the known flaky one; it passed on the next run.
- **Not verified:** how the map looks and reads on the phone at 120 dp, and touch pan and pinch, are left to
  `demo-world` (I3-470, acceptance criterion 6).
