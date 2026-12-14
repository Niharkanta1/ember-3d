# F3-041 — Rooms, doors and transitions

- Status: Implemented (2026-12-14); approved by the developer 2026-12-14
- Phase: 3
- Module / package: `kit-gameplay` (`dev.ember3d.kit.procgen`, using `kit.common`); two small additions to F3-038's
  `SectorLayout` and F3-039's `WorldStreamer`
- Depends on: GD3-001 (decision 1: safe room, cleared rooms stay cleared, no repopulation), F3-029 (`kit.common`:
  `Health`, `Team`, `Spawner`, `Died`), F3-023 (colliders), F3-038 (locks, keys, special rooms), F3-039 (door pieces),
  F3-040 (seen, cleared, open, key state)
- Task: I3-450

## Goal
Make rooms play: entering a room with a fight closes its doors until its enemies are beaten; doors open as the player
walks up to them and stay open; a locked door needs its key, which lies in another room of the sector; after a death
the player returns to a safe room with every cleared room still cleared; and walking between rooms and sectors needs
no load screen.

## Scope
- **`Rooms`** (plain class, `kit.procgen`): the scene calls `update(player, delta)` once a frame (UPDATE phase, after
  the streamer). It knows the player entity's room, runs room fights, opens doors and picks up keys. It listens to
  F3-039's room events and keeps its state in F3-040's `WorldState`.
- **Which room the player is in** comes from the grid, not from trigger colliders: the player's world cell gives the
  sector and the sector cell, and `SectorLayout.roomAt(cellX, cellZ)` (new) gives the room. The player has **entered**
  a room only when they are at least `enterInset` (default 1.5 m) inside its footprint, so a player standing in a
  doorway is in neither room and a closing door never lands on them.
- **Room fights.** A room has a fight when it holds at least one hostile: a level entity of the room with `Health`
  on an enemy team (below), or a `Spawner` of the room whose `waitFor` is `"room.fight"`.
  - Hostiles must have a `Team` other than 0 and other than the player's: props with `Health` (breakable crates)
    are team 0 and do not make a fight.
  - Entering an uncleared room with a fight **starts** it: the room's doors close (and stay shut until it ends), its
    `"room.fight"` spawners start, `RoomFightStarted` is published.
  - The fight **ends** when every such spawner has spawned its `total` and no hostile of the room is alive (level
    hostiles and everything its spawners spawned, from `Spawned`). The room is marked cleared (F3-040), its doors
    return to their saved state (open if they were opened), and `RoomCleared` is published.
  - **A room without a fight is cleared when entered** (open question 2): nothing to beat, no doors close.
  - A `Spawner` with `total` 0 (no end) in a room is a content error: warned once when the room loads, and the room
    can never clear.
  - Cleared rooms stay cleared (GD3-001); a cleared room's level hostiles that were killed stay removed (F3-040).
- **Doors** (`Door` component, added by `Rooms` to every door, locked-door and exit piece when its room loads):
  - a door **opens** when the player comes within `openDistance` (default 2.5 m) of it, unless it is shut by a fight
    or locked without the key; opening is saved (`WorldState.setOpen`) and publishes `DoorOpened`;
  - an open door **stays open**; doors are never closed by walking away;
  - **moving:** an opening door slides down by `Door.travel` (default 3 m) at `Door.speed` (default 6 m/s), and a
    closing one slides back up. The piece's collider moves with it, so a door slid below the floor no longer blocks
    (F3-023 compares heights); no collider switching is needed. A door that is open when its room loads starts
    open (no slide);
  - **locked doors** (F3-038's boss door) open only when the sector's key with the lock's tag has been taken;
    trying without it publishes `DoorLocked` once per approach.
- **Keys:** when a room with a `SectorLayout.Key` loads and the key is not yet taken, `Rooms` spawns the key prefab
  (`RoomsSettings.keyPrefab`) at the room's middle; the player walking within `pickupDistance` (default 1.2 m) takes
  it: the key entity is destroyed, `WorldState` records it (new flag `"s<sx>_<sz>k<tag>"`, F3-040's format), and
  `KeyTaken` is published. Keys belong to their sector only (F3-038).
- **Safe rooms and death:** `safeRoomPosition(sx, sz, out)` gives the middle of a sector's safe room. On a death
  (the game decides when; it calls `abortFight()`) a running fight is abandoned: the room's spawners are reset
  (`started`, `spawned`, `wait`), the entities they spawned are destroyed, its doors return to their saved state,
  and `RoomFightAborted` is published; the room is not cleared, so its fight runs again next time (killed level
  hostiles stay dead). The game then moves the player to `safeRoomPosition` of the current sector and calls the
  streamer's `prime` there (F3-039). GD3-001's "returns to a safe room" is the current sector's.
- **Transitions:** nothing new to build: F3-039 has the neighbouring rooms and sectors loaded before the player
  reaches them, and the game's camera follow (F3-012) keeps following. `RoomEntered` lets games change music or
  lighting per room.
- **Additions elsewhere:**
  - `SectorLayout.roomAt(cellX, cellZ)`: the room covering a sector cell, or -1 (a lookup table built once per
    layout; the hash is unchanged);
  - `WorldStreamer.piece(layout, room, socket)`: the entity of the piece at that socket, or `World.NONE`;
  - `WorldState.isKeyTaken(layout, tag)` / `setKeyTaken(layout, tag)`.

## Non-goals
- Enemies and how a room's fight is designed (the game, Phase 4); keys as inventory items (Phase 4,
  `kit.inventory`); a separate `kit.interaction` package (open question 1).
- Door animations from glTF clips (doors slide; a game can swap in an animated prefab later).
- Doors the player closes, switches, levers; fights in rooms the player is not in.

## User-facing behaviour
```java
Rooms rooms = new Rooms(world(), events, streamer, state, context.prefabs(), RoomsSettings.defaults("prefab.key"));
events.on(RoomFightStarted.class, e -> music.play("music.fight"));
events.on(Died.class, e -> {
    if (e.entity() == player) {
        rooms.abortFight();
        int sx = streamer.sectorX(px), sz = streamer.sectorZ(pz);
        rooms.safeRoomPosition(sx, sz, respawn);
        teleport(player, respawn);
        streamer.prime(respawn.x, respawn.z);
    }
});

// every frame, UPDATE phase, after streamer.update:
rooms.update(player, delta);
```
Room modules: an enemy placed in Blender as a prefab node with `Health` and an enemy `Team`, or a spawner node with
`Spawner.waitFor` = `"room.fight"` and a `total`, makes the room a fight room.

## API sketch
```java
package dev.ember3d.kit.procgen;

@PublicApi public final class Rooms {
    public static final String FIGHT = "room.fight";            // Spawner.waitFor of a room's fight spawners
    public Rooms(World world, EventBus events, WorldStreamer streamer, WorldState state, PrefabLibrary prefabs,
            RoomsSettings settings);                             // checks settings.keyPrefab() is in the manifest
    public void update(int player, float delta);                // room tracking, fights, doors, keys
    public void abortFight();                                    // after a death
    public void dispose();
    public SectorLayout currentLayout();                         // the player's room, or null between rooms
    public int currentRoom();                                    // -1 between rooms
    public boolean inFight();
    public Vector3 safeRoomPosition(int sx, int sz, Vector3 out);
}

@PublicApi public record RoomsSettings(int playerTeam, float enterInset, float openDistance, float pickupDistance,
        String keyPrefab) {
    public static RoomsSettings defaults(String keyPrefab);    // team 1, 1.5 m, 2.5 m, 1.2 m
}

/** On door, locked-door and exit pieces; added by Rooms. */
@PublicApi public final class Door {
    public float travel = 3f;      // metres it slides down when open
    public float speed = 6f;       // metres per second
    public boolean open;           // runtime: the wanted state
    public boolean shut;           // runtime: held closed by a fight
    public String lock;            // runtime: key tag, or null
    public float baseY;            // runtime: closed height
    public float slide;            // runtime: 0 closed .. travel open
}

@PublicApi public record RoomEntered(SectorLayout layout, int room) {}
@PublicApi public record RoomFightStarted(SectorLayout layout, int room) {}
@PublicApi public record RoomCleared(SectorLayout layout, int room) {}
@PublicApi public record RoomFightAborted(SectorLayout layout, int room) {}
@PublicApi public record DoorOpened(SectorLayout layout, int room, int socket) {}
@PublicApi public record DoorLocked(SectorLayout layout, int room, int socket, String lock) {}
@PublicApi public record KeyTaken(SectorLayout layout, String tag) {}

// added: SectorLayout.roomAt(int cellX, int cellZ); WorldStreamer.piece(SectorLayout, int room, int socket);
//        WorldState.isKeyTaken(SectorLayout, String) / setKeyTaken(SectorLayout, String)
```
`Door` is a component so prefabs can set `travel` and `speed`; `Rooms` registers nothing in the registry (it adds the
component in code; a prefab that already has one keeps its values). The doors slide in `Rooms.update`, so there is no
separate system to order.

## API review (`CODING_GUIDELINES.md`, "API design")
- **Names:** room, fight, cleared, door, lock, key, safe room: GD3-001's and F3-038's words.
- **Content decides fights:** a room is a fight room by what its module holds (hostiles, fight spawners); no list of
  fight rooms in the rules.
- **Few hooks for games:** events in, `abortFight` and `safeRoomPosition` out; death handling stays the game's.
- **No colliders added:** rooms by grid, doors by distance, which is cheap and testable headless.

## Data model
- New world flag (F3-040's family, reset with the rooms by `resume()`): `"s<sx>_<sz>k<tag>"` = true when the sector's
  key with that tag was taken.
- Fight state is not saved (ADR3-006: nothing inside a fight); a fight interrupted by quitting runs again.

## Dependencies
- `ember-core`: `ember.ecs`, `ember.event`, `ember.data` (`PrefabLibrary`, for key pickups), libGDX `Vector3`.
- `kit.common`: `Health`, `Team`, `Spawner`, `Spawned`, `SpawnerFinished` (ADR3-007 allows it).
- `kit.procgen`: `WorldStreamer`, `WorldState`, `SectorLayout`.

## Lifecycle/resource ownership
- Created with the world's scene after `WorldState` and the streamer; `dispose()` cancels its subscriptions.
- Owns the key entities it spawns (destroyed with their room) and the `Door` components; pieces stay the streamer's.
- Room bookkeeping (hostiles, spawners) lives from `RoomLoaded` to `RoomUnloading`.

## Error handling
- An unknown `keyPrefab` when a key must spawn: `IllegalArgumentException` from the constructor
  (`PrefabLibrary.contains` is checked up front).
- A fight room that can never clear (a `total` 0 spawner): one warning naming the room; the game stays playable
  (the player can still die and return).
- `update` with a dead player entity: nothing happens.

## Performance considerations
- Per frame: one cell lookup for the player, a distance check to the current room's doors and the doors of rooms next
  to it (tens), alive checks of the current fight's hostiles (tens). No allocation when nothing changes.

## Worked example
Seed 42, sector (0, 0). The player leaves the safe room (no fight: cleared at once) and walks to room 4's door: within
2.5 m it slides down and `s0_0r…` records it open. Room 4 has two enemy prefab nodes; 1.5 m inside it the doors behind
the player slide up, `RoomFightStarted` fires, the player kills both, the doors slide down again, `RoomCleared`
fires. Room 11 holds `key.boss`: the key prefab spawns at its middle; walking over it records `s0_0kkey.boss`. The boss
door then opens on approach; without the key it stays shut and `DoorLocked` fires. The player dies in the boss room:
`abortFight()` resets its spawner and opens its doors; the game puts the player at `safeRoomPosition(0, 0)`, and the
cleared rooms 4 and 11 stay cleared.

## Acceptance criteria
1. The current room follows the player with the inset (none in a doorway); `RoomEntered` once per entry.
2. A fight room closes its doors on entry, ends when its hostiles and fight spawners are done, is saved cleared, and
   never fights again; a room without a fight is cleared on entry.
3. Doors open on approach unless shut or locked, stay open, are saved, and start open on reload; a door's collider
   stops blocking once slid down.
4. A locked door opens only after its key was taken; keys spawn only until taken, and taking survives a save.
5. `abortFight()` resets the fight (spawners, spawned enemies, doors) without clearing the room.
6. No allocation in `update` when nothing changes (checked with an allocation count like F3-029's tests).

## Tests
- `RoomsTest` (kit-gameplay; F3-038 test modules; the streamer with a fake builder whose rooms can hold hostiles and
  fight spawners; real `World`, `WorldFlags`, `Health`, `Team`, `Spawner`; the player moved by setting its
  `Transform`): criteria 1–5.
- `RoomsAllocationTest`: criterion 6.
- `SectorLayoutTest` or `SectorGeneratorTest`: `roomAt` agrees with every room's footprint.
- `WorldStreamerTest`: `piece` returns the shared piece from both rooms.
- Commands: `gradlew -q :kits:kit-gameplay:test`, then `gradlew check --continue`.

## Risks/open questions
1. **Package** (the outline's question 1): proposed `kit.procgen`; doors here are the generator's openings, and a
   general `kit.interaction` (switches, levers, doors placed by hand) is still Phase 4's.
2. **Doors close only for a fight** (question 2): proposed — a room without hostiles or fight spawners is cleared on
   entry and never closes its doors.
3. **The safe room after a death is the current sector's** (GD3-001 says "a safe room"): proposed; the nearest
   visited safe room is the alternative.
4. **Hostile = `Health` on a team other than 0 and the player's**, so breakable props (team 0) never start a fight.
   A game whose enemies have no `Team` must give them one.

## Implementation notes (2026-12-14, I3-450)
- **Delivered:** in `kit.procgen`: `Rooms`, `RoomsSettings`, `Door`, the events `RoomEntered`, `RoomFightStarted`,
  `RoomCleared`, `RoomFightAborted`, `DoorOpened`, `DoorLocked`, `KeyTaken`; `SectorLayout.roomAt`,
  `WorldStreamer.piece` (and a package-private `generator()`), `WorldState.isKeyTaken`/`setKeyTaken` (key flags are
  reset with the rooms by `resume()`). Tests: `RoomsTest` (12).
- **Checks run:** `gradlew -q :kits:kit-gameplay:test`: 123 tests, all pass (including the zero-allocation check of
  `Rooms.update` over 1,000 frames). `gradlew -q check --continue`: exit 0, 1,021 tests, no failures.
- **Deviations from the spec:**
  - The allocation check, the `roomAt` check and the shared-piece check are tests in `RoomsTest`, not separate
    classes (`RoomsAllocationTest`, `SectorGeneratorTest`, `WorldStreamerTest`).
  - `Door.warned` (runtime) was added, so `DoorLocked` fires once per approach.
  - **Layouts are matched by identity:** `Rooms` and `WorldStreamer.piece` expect the streamer's own instance
    (`streamer.layout(sx, sz)`); a layout regenerated elsewhere is equal in content but not found. A dropped and
    regenerated sector is a new instance, which the events carry.
  - A fight room that unloads (the player teleported away) has its fight aborted, as after a death.
- **Not verified:** real door prefabs with colliders sliding below the floor (needs glTF and the collision system in a
  running scene) — in `demo-world`, I3-470.
