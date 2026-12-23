# F3-140 — Drivers

- Status: Written 2026-12-23 for Phase 8 under the developer's standing approval ("proceed with the implementation without
  the approval. choose recommended defaults", 2026-12-23); not reviewed by them yet
- Phase: 8
- Module / package: `kit.vehicle`
- Depends on: F3-138, F3-139
- Tasks: I3-1430

## Goal
Cars that race by themselves: they brake for bends, overtake, get free when stuck, and are beatable.

## Scope
- **`Driver`** (component): `skill` 0 to 1, `side` (the line it likes), `keepUp` (how much it waits for or chases the
  player), seconds it takes to react at the start.
- **`DriverSystem`:** fills `VehicleControl`. It steers for a point ahead on the track, farther at speed; its speed comes from
  the bends within its way to stop and the grip its skill dares to use; it cuts bends from outside to inside.
- **Others:** it goes to the free side of a slower car ahead, and brakes if there is none.
- **Stuck:** after 2 s without going on it drives back a little, after 6 s it asks for `putBack`.

## Non-goals
Learned racing lines, tactics, driving off the track, traffic on roads.

## Performance
Five drivers: 0.1 ms a step on the phone; no garbage.

## Acceptance criteria
1. Each skill from 0 to 1 in steps of a quarter drives three laps on both tracks of the demo without being put back more than
   once a lap; a higher skill is never slower by more than 1%.
2. Six drivers finish a race of three laps on both tracks.
3. A driver placed facing a wall is back on its way within 10 s.
4. With `keepUp` 1 the first and a player at 80% speed are less than half a lap apart after three laps.

## Tests
`DriverTest` in the demo's core: it needs a track and physics.
