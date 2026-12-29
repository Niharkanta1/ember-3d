# F3-177 — Enemies find their way in streamed rooms

- Status: Implemented 2026-12-29, not reviewed by the developer yet (spec approved 2026-12-28)
- Phase: 11, part A
- Module / package: `kits/kit-gameplay` (`kit.procgen`, `kit.ai`), `demos/demo-world`, `games/ember-shooter`
- Depends on: F3-025, F3-030 (swarms), F3-086 (grids that move); beside I3-1810
- Tasks: I3-1820

## Goal
In `demo-world` and `ember-shooter` enemies walk straight at the player and slide along crates, or stay behind them.
They shall walk round. This is a known limit of guide chapters 03 and 04.

**Why it is so:** the grid had a fixed origin, and the world takes one `SwarmSystem`, so both games gave it an empty
grid and set `Swarm.directDistance` to 40 m. Since F3-086 `NavGrid.moveBy` moves a grid, as `GroundNav` does for
generated ground; rooms never got it.

## Scope
1. **`RoomNav`** in `kit.procgen`: one `NavGrid` that follows the player over the streamed rooms. When a room is
   loaded its floor opens the cells and its solid colliders close them; when it goes, they are closed. Shut doors are
   closed cells, open ones are open.
2. **Props that break** (barrels) open their cells again.
3. **`demo-world` and `ember-shooter`** use it; `directDistance` in their prefabs goes back to the default of 3 m.
4. **The enemies' alarm** (`EnemyStates.alert`): meant to let new enemies know where the player is, but it runs before
   the enemy's components exist and does nothing. See question 1.

## Non-goals
Ways through several rooms (enemies stay in their fight), navmeshes for these games, enemies that shoot from cover.

## User-facing behaviour
A crate no longer protects from a chaser. Fights get somewhat harder.

## API sketch
```java
RoomNav nav = new RoomNav(world, events, streamer, 48, 0.5f);      // 48 x 48 m around the player, half metre cells
world.addSystem(new SwarmSystem(world, collision, nav.grid()));
nav.update(player.x, player.z);                                    // each frame, after streamer.update
```

## API review
- **Happy path:** three lines. **Names:** as `GroundNav`. **Units:** metres.
- **Per-frame calls:** `update`; allocates nothing. **Cost:** a room's cells when it loads (Javadoc), moving when the
  player has gone 4 m.
- **Internal state:** the grid is handed out to be read; its Javadoc says that `RoomNav` writes it.
- **Misuse:** a size that is no multiple of the cell → `IllegalArgumentException` with both numbers.

## Data model
For each loaded room a list of closed cells, thrown away with the room. Nothing is saved.

## Dependencies
None new.

## Lifecycle/resource ownership
`RoomNav` belongs to the scene and ends its event subscriptions in `dispose()`.

## Error handling
A room without a floor box is closed as a whole and named once in the log.

## Performance considerations
Phone: marking a room 1 ms at most, in the frame after it is built; the flow field as `FlowField.update(cells)`
allows, spread over frames; 0.5 ms a frame at most in a fight with 30 enemies.

## Worked example
As the sketch; `WorldScene` loses its placeholder grid.

## Acceptance criteria
1. In a test room with a row of crates 30 chasers all reach the player within twice the time of the straight way.
2. In 200 generated rooms every spawner has a way to every door that is open; the exceptions are listed as faults of
   the room.
3. No enemy walks through a shut door, and all go through once it opens.
4. The phone's limits; `ember-shooter`'s scripted run still ends with the Warden beaten.

## Tests
`RoomNavTest` (loading, dropping, doors, barrels, moving), `RoomWaysTest` (criterion 2), the fight of criterion 1, an
allocation test, the scripted runs of both.

## Risks and open questions
1. **Question: shall new enemies know where the player is?** *Proposed:* no. The dead `alert` calls are removed and
   enemies notice by sight as they have since the game was accepted. Making them work too would harden every fight
   twice.
2. **Balance:** the scripted run shows only whether the game can be won. How it feels is the developer's to judge.

## Implementation notes (2026-12-29)
**What was built**
- `kit.procgen.RoomNav`: a grid around the player that moves when the player is 4 m from its middle. A loaded room's
  footprint is open but for its solid colliders, grown by 0.4 m. It looks at every door and at 64 other solid things
  a frame; what is gone or has sunk below 0.5 m opens its cells again. A move works out only the strips that are new.
- `SwarmSystem.spreadFields()`: the flow fields are made 512 cells a step and every half second, as on ground with
  heights. Games that do not call it make them as before.
- `SwarmSystem` on a flat grid: an enemy on a closed cell, pushed against a crate, goes to the nearest open cell with a
  way. Before it stood still. This holds for every game with a flat grid.
- `demo-world` and `ember-shooter` use both; `directDistance` is 3 m again; `EnemyStates.alert` is gone.
- `ember-shooter`'s `MapScene` (a map played from the editor) has no streamer, so it marks a fixed grid of 96 m around
  the player's start with `NavGridBuilder`, and marks a broken prop's place again.
- `demo-world`'s walk also logs the longest time the grid took ("ways worst").

**Measured**

| | Limit | Result |
|---|---|---|
| 30 chasers round a row of crates (criterion 1) | twice the straight way | 385 frames, straight on 215: 1.8 times |
| Ways from every spawner to every open door, 200 rooms | all | all |
| Phone: the grid in a frame | 1 ms | 99 in 100 frames within 0.44 ms; 2 of 2,647 over 1 ms, the worst 1.1 ms |
| Phone: steering with 30 chasers and more, in a frame | 0.5 ms | 99 in 100 frames within 0.49 ms, the worst 1.2 ms |

The two phone rows come from a walk of 12 rooms in the profile build with 30 more chasers in each fight, put in for the
measurement only. Two plain walks of 15 rooms with the final
code: the grid's worst frame 1.4 ms in both; pictures later than 20 ms 0.04 and 0.05%; later than 33.4 ms one (100 ms)
in the first round and none in the second. That one is at the first enemy attack, as in F3-176's notes.

**Deviations**
- The constructor takes the rooms' cell size instead of the streamer: `RoomNav(world, events, 12f, 56f, 0.5f)`. The
  scenes add their systems before they have a streamer, and the events carry all the rest.
- The games' grid is 56 m, not 48: in a room of 24 m an enemy at the far end would else be beyond the grid's edge.
- No room has a floor collider, so the footprint in the layout is the floor. "A room without a floor box" cannot
  occur, and its log line was left out.
- Marking a room takes several frames instead of one (four solid things a frame), to keep to the limit. Rooms are
  loaded 48 m ahead.
- `updateAll` was added for the time behind the loading screen.
- `RoomWaysTest` is in `demo-world`, whose rooms are the shooter's too. The kit's test rooms have no props. It holds
  criteria 1 and 3 as well.

**Not verified**
- The two phone limits hold in 99 of 100 frames, not in every one: single frames are over them.
- How the fights feel. Nobody has played either game since the change.
- `ember-shooter` on the phone; its scripted run in the tests ends with the Warden beaten.
- The Brute is wider (0.45 m) than the 0.4 m the ways are made for, so it rubs along corners.
