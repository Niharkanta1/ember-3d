# F3-177 — Enemies find their way in streamed rooms

- Status: Ready; approved by the developer 2026-12-28 with the proposed answers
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
