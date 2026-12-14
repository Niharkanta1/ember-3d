# F3-040 — World persistence

- Status: Implemented (2026-12-14); approved by the developer 2026-12-14
- Phase: 3
- Module / package: `kit-gameplay` (`dev.ember3d.kit.procgen`); no `ember-core` change (`WorldFlags` and `SaveData`
  as they are)
- Depends on: ADR3-006 (persistence, versioning), GD3-001 (decision 1: cleared rooms stay cleared, no repopulation),
  F3-038 (room keys, `VERSION`), F3-039 (`RoomLoaded`, `RoomUnloading`), Ember2D's saves and world flags
  (`ember.save`, F-013), spike S3-08 (layout B: 1.3 KB for 50 explored rooms)
- Task: I3-440

## Goal
A world explored across several sessions comes back as it was left: the same layout from the saved seed and
generator version, and in each room only what changed — seen, cleared, doors opened, props broken, loot taken. The
save stays small because layouts are never saved, only the changes.

## Scope
- **`WorldState`** (new, `kit.procgen`): the persistent state of a generated world, kept in the play-through's
  `WorldFlags` (so it goes into save slots with every other flag, F-013). It listens to F3-039's room events.
- **World header** (flags): `world.seed` (the seed as a decimal string; flags have no long) and `world.generator`
  (`SectorGenerator.VERSION` the world was made with). `begin(seed)` writes them for a new world; `seed()` reads them.
- **Room state, one flag per changed room** (S3-08 layout B), key `roomKey` = `"s<sx>_<sz>r<n>"`, value
  `"<state>,<opened>,<removed>"`:
  - `state`: bits in base 36 — 1 seen, 2 cleared;
  - `opened`: the room's sockets whose door is open, a bit per socket, base 36;
  - `removed`: the room's level entities that are gone for good, as indices into the room's entity list
    (`RoomLoaded.entities`, which follows the node order of the module's glTF file), base 36, joined with `.`;
  - trailing empty fields are left out: a room only seen is `"1"`; `"3,4,2.a"` is seen and cleared, socket 2's door
    open, entities 2 and 10 removed.
  A room without a flag is unchanged (not seen). Seen is set the first time a room loads, so the minimap (F3-042)
  can draw explored rooms from flags alone.
- **Removed entities are found, not reported.** At `RoomUnloading`, and when the game calls `capture()` before
  saving, every entity of a loaded room's list that is no longer alive is recorded as removed: a crate the player
  broke, loot picked up, an enemy placed in the module (a prefab node) that was killed. Game code does nothing extra;
  destroying the entity is enough. Entities the game spawns itself (wave enemies, effects) are not in the list and are
  not saved.
- **Applied at load.** At `RoomLoaded`, the room's removed entities are destroyed before other handlers run (the
  `WorldState` subscribes first; F3-043's scene creates it before anything else that listens), so a game spawning
  enemies at `RoomLoaded` sees the room as it was left.
- **Doors and clearing** are recorded here and acted on by F3-041:
  - `isOpen(layout, room, socket)` / `setOpen(layout, room, socket, open)`. A door between two rooms is one opening
    (F3-039); its state is stored on one owner so both rooms agree: for a connection, room A of the `Connection`; for
    an exit between sectors, the room on the −X / −Z side of the edge. Caps never open.
  - `isCleared(layout, room)` / `setCleared(layout, room)`; GD3-001: a cleared room stays cleared (no
    repopulation), so there is no "uncleared".
  - `isSeen(sx, sz, room)`.
- **Generator version check:** `begin(seed)` for a new world; `resume()` for a loaded save returns how it went:
  - `SAME`: the save's `world.generator` is this build's `VERSION`;
  - `ROOMS_RESET`: it is older; every room flag is removed (the layout would differ, so room states would land on
    the wrong rooms), the seed is kept and `world.generator` updated. The game tells the player (open question 1);
  - a newer version or a missing header: `ProcgenException` ("this save was made by a newer game").
  Nothing is silently reshaped.
- **Size check:** 50 explored rooms with changes stay under 4 KB of flags JSON (S3-08 measured 1.3 KB).

## Non-goals
- Saving enemy positions, fights in progress, decals or anything inside a fight (ADR3-006).
- Keeping old generator versions in code (open question 1); migrating room states between versions.
- Saving when to save (checkpoints, autosave): the game decides; Phase 4's menus.
- Moving or changing entities other than removing them (a pushed crate comes back where it was).

## User-facing behaviour
```java
WorldState state = new WorldState(world(), events, context.flags());   // before other RoomLoaded listeners
if (newGame) {
    state.begin(seed);
} else if (state.resume() == WorldState.Resume.ROOMS_RESET) {
    toast("This world was updated: its rooms were reset.");
}
WorldStreamer streamer = new WorldStreamer(world(), events, generator, state.seed(), builder, settings);

// a fight ends (F3-041):
state.setCleared(layout, room);
// saving (Phase 4 menus):
state.capture();
context.flags().save(slotData);
```

## API sketch
```java
package dev.ember3d.kit.procgen;

@PublicApi public final class WorldState {
    public enum Resume { SAME, ROOMS_RESET }
    public static final String SEED = "world.seed";
    public static final String GENERATOR = "world.generator";

    public WorldState(World world, EventBus events, WorldFlags flags);   // subscribes to RoomLoaded, RoomUnloading
    public void dispose();                                                 // cancels the subscriptions

    public void begin(long seed);                                          // a new world: writes the header
    public Resume resume();                                                // a loaded save; ProcgenException if newer
    public long seed();                                                    // ProcgenException without a header

    public boolean isSeen(int sx, int sz, int room);
    public boolean isCleared(SectorLayout layout, int room);
    public void setCleared(SectorLayout layout, int room);
    public boolean isOpen(SectorLayout layout, int room, int socket);
    public void setOpen(SectorLayout layout, int room, int socket, boolean open);
    public boolean isRemoved(SectorLayout layout, int room, int entityIndex);

    public void capture();                                                 // records removals in loaded rooms
    public int roomFlagCount();                                            // changed rooms (tests, debug overlay)
}
```

## API review (`CODING_GUIDELINES.md`, "API design")
- **Names:** seen, cleared, open, removed: GD3-001's words; `begin`/`resume` for a new and a loaded world.
- **One store:** everything is in `WorldFlags`, so saving a slot saves the world; no second save path.
- **Nothing to remember for game code:** removals are found by liveness, so a game cannot forget to report one.
- **Layout in, keys inside:** methods take the layout and room index, not keys, so the owner rule for doors cannot be
  got wrong by callers.

## Data model
- Flags (strings unless noted): `world.seed` (decimal long), `world.generator` (int), and one `s<sx>_<sz>r<n>` per
  changed room as above. In the slot they are under `flags` (F-013) like every other flag.
- Entity indices depend on the module's node order: editing a room module so that nodes are reordered, added before
  others or removed changes which entities a save removes. That is a content change; the guide (G3-3) says so, and a
  module that is edited after release should only append nodes (open question 2).

## Dependencies
- `ember-core`: `ember.save` (`WorldFlags`), `ember.ecs` (`World`), `ember.event` (`EventBus`, `Subscription`).
- `kit.procgen`: `SectorLayout`, `SectorGenerator.VERSION`, F3-039's events.

## Lifecycle/resource ownership
- Created with the world's scene, before the streamer's first `prime`; `dispose()` when the scene ends. It holds the
  entity lists of loaded rooms only between `RoomLoaded` and `RoomUnloading` (it copies them: F3-039's arrays are
  valid during the handler only).
- Loading a slot: the game loads the flags (`WorldFlags.load`), then calls `resume()`, then primes the streamer.

## Error handling
- A malformed room flag (hand-edited save, a bug): the room is treated as unchanged and one warning is logged with the
  key; the bad flag is replaced the next time the room changes.
- An index beyond a room's entity list (the module lost nodes): ignored, with one warning per room.
- Newer generator version or no header on `resume()`/`seed()`: `ProcgenException` with the versions.
- `setOpen` on a cap or an out-of-range socket, or a room index out of range: `IllegalArgumentException`.

## Performance considerations
- `RoomLoaded`: parse one flag, destroy the listed entities; `RoomUnloading` and `capture()`: one `isAlive` per entity
  of each loaded room. Both are small against loading a room (2–3 ms on the phone).
- Flags are strings; a change rewrites one short string (allocation only on changes, not per frame).

## Worked example
Seed 42, the player enters sector (0, 0)'s room 3, which has 14 entities from its module (2 crates at indices 5 and 6,
a loot pickup at 9). On `RoomLoaded` the flag `s0_0r3` = `"1"` (seen) is written. The player breaks crate 5, takes the
loot, wins the fight (`setCleared`) and opens the door at socket 2 (`setOpen`); room 3 is room A of that connection,
so the flag holds it. Walking away unloads room 3: entities 5 and 9 are dead, so the flag becomes `"3,4,5.9"`. After
a save and a restart, `resume()` returns `SAME`, the streamer loads room 3 again, and `WorldState` destroys entities 5
and 9 before the game's own `RoomLoaded` handler runs; the door piece reads `isOpen` and starts open (F3-041).

## Acceptance criteria
1. A new world writes the header; `seed()` returns it after the flags are saved to a slot's `SaveData` and loaded.
2. Removed entities (destroyed while the room was loaded) are destroyed again when the room loads, before the next
   `RoomLoaded` handler, and stay recorded across saves; others come back.
3. Seen, cleared and open states round-trip through a save; a door reads the same from both of its rooms, including
   exits between two sectors.
4. A save from an older `VERSION` resumes with `ROOMS_RESET` and no room flags; a newer one fails with a clear message.
5. 50 changed rooms take under 4 KB of flags JSON.
6. Malformed flags and out-of-range indices are ignored with a warning, never a crash.

## Tests
- `WorldStateTest` (kit-gameplay; the F3-038 test modules, `WorldStreamer` with the fake builder from
  `WorldStreamerTest` making several entities per room, real `WorldFlags` and `SaveData`): criteria 1–6, a full cycle
  "walk, break, save to JSON, new world and flags, load, walk back".
- Commands: `gradlew -q :kits:kit-gameplay:test`, then `gradlew check --continue`.

## Risks/open questions
1. **Old generator versions** (the outline's question 1): proposed — no old versions in code; an older save resumes
   with its rooms reset (seed kept, the world regenerated by the current version), and the game says so. Keeping old
   generators is possible later by version-checking in the game's own code.
2. **Entity identity by node order:** proposed as in S3-08. The alternative, node names (robust to reordering, about
   3× the save size), can come later if module edits after release turn out common.
3. **Killed enemies placed in modules stay dead** (the outline's question 2): with GD3-001's "no repopulation", an
   enemy that is a node of the room module is removed once killed, cleared or not. Wave enemies spawned by game code
   are the game's (F3-041 respawns an uncleared room's fight from scratch). Proposed: yes.
4. **Deferred destruction:** an entity destroyed during system iteration stays alive until the world applies it;
   `capture()` should be called between frames (when saving), which is where saves happen anyway.

## Implementation notes (2026-12-14, I3-440)
- **Delivered:** `kit.procgen.WorldState` (and a `package-info` line); `WorldStateTest` (9 tests).
- **Checks run:** `gradlew -q :kits:kit-gameplay:test --tests ...WorldStateTest`: 9/9 pass; 50 changed rooms
  (two entities removed, cleared, one door open each) take 1,205 bytes of flags JSON (budget 4 KB). `gradlew -q check
  --continue`: exit 0, 1,009 tests, no failures (`package-info` javadoc edited after the check; comment only).
- **Deviations from the spec:**
  - **Doors between sectors are flags of their own,** `"s<sx>_<sz>x<side>"` (boolean, side 0 or 1, named by the
    sector on the edge's −X / −Z side), not bits of a room flag: the owning room is in the neighbouring sector, whose
    layout a caller need not have. Both sectors still read the same value; `resume()` resets these with the rooms.
  - The opened sockets are a 64-bit set, so a module's sockets above index 63 cannot be stored (a 16 × 16 module has
    at most 64 edge sockets).
- **Not verified:** real room modules (glTF node order as entity identity) — in `demo-world`, I3-470.
